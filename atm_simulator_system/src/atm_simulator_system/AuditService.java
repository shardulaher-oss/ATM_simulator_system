package atm_simulator_system;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.time.Instant;

/**
 * Persists audit records into a dedicated audit database using plain JDBC.
 *
 * <p>The audit store ({@code atmauditdb}) is deliberately separate from the
 * operational {@code atmsimulatorsystem} database, so auditing is isolated from
 * the transactional system.</p>
 *
 * <p>Idempotency is enforced by a UNIQUE constraint on {@code transaction_id}:
 * replaying the same event (Kafka's at-least-once delivery) does not create
 * duplicate audit rows.</p>
 *
 * <p>Connection settings are overridable via the {@code AUDIT_DB_URL},
 * {@code AUDIT_DB_USER} and {@code AUDIT_DB_PASSWORD} environment variables.</p>
 */
public class AuditService {

    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/atmauditdb"
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASSWORD = "";

    private final String url;
    private final String user;
    private final String password;

    public AuditService() {
        this.url = env("AUDIT_DB_URL", DEFAULT_URL);
        this.user = env("AUDIT_DB_USER", DEFAULT_USER);
        this.password = env("AUDIT_DB_PASSWORD", DEFAULT_PASSWORD);
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? def : v;
    }

    /**
     * Insert an audit row for the event.
     *
     * @return {@code true} if a new row was written, {@code false} if the event
     *         had already been audited (duplicate transaction id)
     * @throws Exception if the database is unreachable or the write fails, so the
     *         caller can decide whether to retry
     */
    public boolean recordAudit(WithdrawalEvent event) throws Exception {
        String sql = "INSERT INTO transaction_audit "
                + "(transaction_id, account_reference, transaction_type, amount, "
                + " transaction_timestamp, transaction_status, audit_created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";

        try (Connection c = DriverManager.getConnection(url, user, password);
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, event.getTransactionId());
            ps.setString(2, event.getAccountReference());
            ps.setString(3, event.getTransactionType());
            ps.setLong(4, event.getAmount());
            ps.setString(5, event.getTimestamp());
            ps.setString(6, event.getStatus());
            ps.setTimestamp(7, Timestamp.from(Instant.now()));
            ps.executeUpdate();
            return true; // a new audit row was written
        } catch (SQLIntegrityConstraintViolationException duplicate) {
            // The UNIQUE(transaction_id) constraint was violated, i.e. this event
            // was already audited. At-least-once delivery can legitimately replay
            // an event, so this is a safe no-op rather than an error. Any other
            // SQLException (e.g. the database being down) propagates so the
            // AuditConsumer can retry instead of silently dropping the event.
            return false;
        }
    }
}
