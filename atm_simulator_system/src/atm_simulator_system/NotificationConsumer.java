package atm_simulator_system;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.errors.WakeupException;

import java.time.Duration;
import java.util.List;

/**
 * Independent consumer (group {@value KafkaConfig#GROUP_NOTIFICATION}) that
 * turns successful withdrawal events into customer notifications.
 *
 * <p>Runs as its own process:
 * {@code java atm_simulator_system.NotificationConsumer}. Because it is in its
 * own consumer group, it is completely independent of the audit consumer:
 * stopping or crashing one does not affect the other, and both receive every
 * event.</p>
 */
public final class NotificationConsumer {

    private final NotificationService notificationService = new NotificationService();

    public static void main(String[] args) {
        new NotificationConsumer().run();
    }

    public void run() {
        KafkaConsumer<String, String> consumer =
                new KafkaConsumer<>(KafkaConfig.consumerProperties(KafkaConfig.GROUP_NOTIFICATION));

        // Let Ctrl+C / shutdown break out of poll() cleanly.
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
        System.out.println("[NotificationConsumer] started; group=" + KafkaConfig.GROUP_NOTIFICATION
                + " topic=" + KafkaConfig.TOPIC_TRANSACTION_EVENTS
                + " broker=" + KafkaConfig.bootstrapServers());
        try {
            while (true) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, String> record : records) {
                    handleRecord(record);
                }
                if (!records.isEmpty()) {
                    // Commit only after the batch was processed (at-least-once).
                    consumer.commitSync();
                }
            }
        } catch (WakeupException expectedOnShutdown) {
            // normal shutdown signal
        } finally {
            consumer.close();
            System.out.println("[NotificationConsumer] stopped.");
        }
    }

    private void handleRecord(ConsumerRecord<String, String> record) {
        try {
            WithdrawalEvent event = WithdrawalEvent.fromJson(record.value());
            if (event.isSuccessfulWithdrawal()) {
                notificationService.notifyWithdrawal(event);
            } else {
                System.out.println("[NotificationConsumer] skipping non-withdrawal event ("
                        + event.getTransactionType() + "/" + event.getStatus() + ")");
            }
        } catch (Exception e) {
            // A single malformed message must not kill the consumer; log and move on.
            System.err.println("[NotificationConsumer] failed to process record at offset "
                    + record.offset() + ": " + e);
        }
    }
}
