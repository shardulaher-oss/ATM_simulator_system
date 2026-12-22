package atm_simulator_system;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Properties;

/**
 * Central place for Kafka connection settings so the producer and both
 * consumers stay in sync.
 *
 * <p>The broker address is configurable (see {@link #bootstrapServers()}) so the
 * same build runs against a local Docker broker in development and a real
 * cluster elsewhere, with no code change.</p>
 */
public final class KafkaConfig {

    /** The single topic that carries all transaction events. */
    public static final String TOPIC_TRANSACTION_EVENTS = "transaction-events";

    /** Independent consumer groups: each group receives every event. */
    public static final String GROUP_NOTIFICATION = "atm-notification-group";
    public static final String GROUP_AUDIT = "atm-audit-group";

    private static final String DEFAULT_BOOTSTRAP = "localhost:9092";

    private KafkaConfig() { }

    /**
     * Resolves the broker address from, in order: the
     * {@code kafka.bootstrap.servers} system property, the
     * {@code KAFKA_BOOTSTRAP_SERVERS} environment variable, or the local
     * development default {@code localhost:9092}.
     */
    public static String bootstrapServers() {
        String fromProp = System.getProperty("kafka.bootstrap.servers");
        if (fromProp != null && !fromProp.isBlank()) {
            return fromProp.trim();
        }
        String fromEnv = System.getenv("KAFKA_BOOTSTRAP_SERVERS");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }
        return DEFAULT_BOOTSTRAP;
    }

    /** Producer configuration tuned for durability without blocking the UI. */
    public static Properties producerProperties() {
        Properties p = new Properties();
        p.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers());
        p.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        p.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        // Durability: wait for all in-sync replicas; idempotence + retries make
        // transient broker errors safe to retry without creating duplicates.
        p.put(ProducerConfig.ACKS_CONFIG, "all");
        p.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        p.put(ProducerConfig.RETRIES_CONFIG, 3);
        // Keep timeouts short so a dead broker surfaces quickly. We also publish
        // off the Swing thread (see KafkaProducerService), so the UI never waits.
        // delivery.timeout.ms must be >= request.timeout.ms + linger.ms.
        p.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5000);
        p.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 10000);
        p.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 20000);
        return p;
    }

    /** Consumer configuration shared by both consumer groups. */
    public static Properties consumerProperties(String groupId) {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // A brand-new group reads events already on the topic from the start.
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // Commit offsets manually, only after a record is fully processed, so a
        // crash mid-processing re-delivers the event instead of dropping it.
        p.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        p.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 50);
        return p;
    }
}
