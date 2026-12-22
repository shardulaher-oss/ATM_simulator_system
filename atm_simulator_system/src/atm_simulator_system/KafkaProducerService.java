package atm_simulator_system;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Publishes withdrawal events to Kafka.
 *
 * <p>Design goals:</p>
 * <ul>
 *   <li>The caller (the Swing withdrawal screen) never blocks and never fails
 *       because of Kafka. Publishing happens on a background thread and every
 *       error is caught and logged, so a withdrawal that already committed to
 *       MySQL is never undone just because the broker is slow or down.</li>
 *   <li>A single shared producer is reused for the life of the app — producers
 *       are thread-safe and relatively expensive to create.</li>
 * </ul>
 */
public final class KafkaProducerService {

    private static volatile KafkaProducerService instance;

    private final Producer<String, String> producer;
    private final ExecutorService publishExecutor;

    private KafkaProducerService() {
        this.producer = new KafkaProducer<>(KafkaConfig.producerProperties());
        this.publishExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "kafka-withdrawal-publisher");
            t.setDaemon(true);
            return t;
        });
        Runtime.getRuntime().addShutdownHook(new Thread(this::close, "kafka-producer-shutdown"));
    }

    /** Lazily create the shared producer service (double-checked locking). */
    public static KafkaProducerService getInstance() {
        if (instance == null) {
            synchronized (KafkaProducerService.class) {
                if (instance == null) {
                    instance = new KafkaProducerService();
                }
            }
        }
        return instance;
    }

    /**
     * Publish a withdrawal event asynchronously. Returns immediately; delivery
     * success or failure is logged via the send callback. Kafka being
     * unavailable never propagates to the caller.
     */
    public void publishWithdrawal(WithdrawalEvent event) {
        if (event == null) {
            return;
        }
        publishExecutor.submit(() -> doPublish(event));
    }

    private void doPublish(WithdrawalEvent event) {
        try {
            String key = event.getAccountReference();
            String value = event.toJson();
            ProducerRecord<String, String> record =
                    new ProducerRecord<>(KafkaConfig.TOPIC_TRANSACTION_EVENTS, key, value);
            producer.send(record, (metadata, exception) -> {
                if (exception != null) {
                    System.err.println("[KafkaProducer] FAILED to publish event "
                            + event.getTransactionId() + ": " + exception);
                } else {
                    System.out.println("[KafkaProducer] published event "
                            + event.getTransactionId() + " to " + metadata.topic()
                            + "-" + metadata.partition() + "@" + metadata.offset());
                }
            });
        } catch (Exception e) {
            // e.g. broker unreachable beyond max.block.ms. The withdrawal is
            // already committed in MySQL, so we only lose the event, which is
            // acceptable for this demo (see the Outbox note in KAFKA_INTEGRATION.md).
            System.err.println("[KafkaProducer] could not publish event "
                    + event.getTransactionId() + ": " + e);
        }
    }

    /** Flush pending sends and release resources. Safe to call more than once. */
    public void close() {
        try {
            publishExecutor.shutdown();
            publishExecutor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // already shutting down
        }
        try {
            producer.flush();
            producer.close();
        } catch (Exception ignored) {
            // already closed
        }
    }
}
