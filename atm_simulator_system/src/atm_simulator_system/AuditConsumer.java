package atm_simulator_system;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;

import java.time.Duration;
import java.util.List;

/**
 * Independent consumer (group {@value KafkaConfig#GROUP_AUDIT}) that writes an
 * audit record for every successful withdrawal event.
 *
 * <p>Runs as its own process:
 * {@code java atm_simulator_system.AuditConsumer}. It works entirely
 * independently of the notification consumer (different consumer group), so a
 * failure in one never affects the other.</p>
 *
 * <p>Reliability model: offsets are committed only after the audit row is
 * safely written. If the database is temporarily unavailable, the consumer
 * rewinds to the failed record and retries on the next poll rather than
 * dropping the event. A malformed (poison) message is logged and skipped so it
 * cannot wedge the consumer forever.</p>
 */
public final class AuditConsumer {

    private static final long DB_RETRY_BACKOFF_MS = 2000L;

    private final AuditService auditService = new AuditService();

    public static void main(String[] args) {
        new AuditConsumer().run();
    }

    public void run() {
        KafkaConsumer<String, String> consumer =
                new KafkaConsumer<>(KafkaConfig.consumerProperties(KafkaConfig.GROUP_AUDIT));

        final Thread mainThread = Thread.currentThread();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            consumer.wakeup();
            try {
                mainThread.join();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }));

        consumer.subscribe(List.of(KafkaConfig.TOPIC_TRANSACTION_EVENTS));
        System.out.println("[AuditConsumer] started; group=" + KafkaConfig.GROUP_AUDIT
                + " topic=" + KafkaConfig.TOPIC_TRANSACTION_EVENTS
                + " broker=" + KafkaConfig.bootstrapServers());
        try {
            while (true) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
                boolean retryLater = false;

                for (ConsumerRecord<String, String> record : records) {
                    WithdrawalEvent event;
                    try {
                        event = WithdrawalEvent.fromJson(record.value());
                    } catch (Exception parseError) {
                        // Poison message: log and skip so we don't loop forever.
                        System.err.println("[AuditConsumer] skipping unreadable record at offset "
                                + record.offset() + ": " + parseError);
                        continue;
                    }

                    if (!event.isSuccessfulWithdrawal()) {
                        continue;
                    }

                    try {
                        boolean inserted = auditService.recordAudit(event);
                        System.out.println("[AuditConsumer] " + (inserted ? "audited" : "already audited")
                                + " txn " + event.getTransactionId() + " (Rs. " + event.getAmount() + ")");
                    } catch (Exception dbError) {
                        // Temporary DB failure: rewind to this record so it (and
                        // the rest of the batch) is re-delivered on the next poll.
                        // Offsets are NOT committed, so nothing is lost.
                        System.err.println("[AuditConsumer] DB write failed for txn "
                                + event.getTransactionId() + "; will retry: " + dbError);
                        consumer.seek(new TopicPartition(record.topic(), record.partition()), record.offset());
                        retryLater = true;
                        sleepQuietly(DB_RETRY_BACKOFF_MS);
                        break;
                    }
                }

                if (!retryLater && !records.isEmpty()) {
                    consumer.commitSync();
                }
            }
        } catch (WakeupException expectedOnShutdown) {
            // normal shutdown signal
        } finally {
            consumer.close();
            System.out.println("[AuditConsumer] stopped.");
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
