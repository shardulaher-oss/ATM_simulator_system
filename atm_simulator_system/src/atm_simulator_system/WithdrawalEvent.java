package atm_simulator_system;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable value object describing a single withdrawal transaction as it is
 * published to the Kafka {@code transaction-events} topic.
 *
 * <p>The event deliberately never carries the customer's PIN. The account is
 * identified only by a masked reference (e.g. a masked card number), which is
 * safe to log and to persist in the audit store.</p>
 */
public final class WithdrawalEvent {

    public static final String TYPE_WITHDRAWAL = "WITHDRAWAL";
    public static final String STATUS_SUCCESS = "SUCCESS";

    private final String transactionId;
    private final String accountReference; // masked, never the PIN
    private final String transactionType;
    private final long amount;
    private final String timestamp;        // ISO-8601
    private final String status;

    public WithdrawalEvent(String transactionId, String accountReference,
                           String transactionType, long amount,
                           String timestamp, String status) {
        this.transactionId = Objects.requireNonNull(transactionId, "transactionId");
        this.accountReference = Objects.requireNonNull(accountReference, "accountReference");
        this.transactionType = Objects.requireNonNull(transactionType, "transactionType");
        this.amount = amount;
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
        this.status = Objects.requireNonNull(status, "status");
    }

    public String getTransactionId()    { return transactionId; }
    public String getAccountReference() { return accountReference; }
    public String getTransactionType()  { return transactionType; }
    public long getAmount()             { return amount; }
    public String getTimestamp()        { return timestamp; }
    public String getStatus()           { return status; }

    /** True only for a successful WITHDRAWAL event (what both consumers act on). */
    public boolean isSuccessfulWithdrawal() {
        return TYPE_WITHDRAWAL.equals(transactionType) && STATUS_SUCCESS.equals(status);
    }

    /** Serialize to the JSON form carried as the Kafka record value. */
    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("transactionId", transactionId);
        m.put("accountReference", accountReference);
        m.put("transactionType", transactionType);
        m.put("amount", amount);
        m.put("timestamp", timestamp);
        m.put("status", status);
        return JsonSupport.toJson(m);
    }

    /** Reconstruct an event from the JSON form carried on the topic. */
    public static WithdrawalEvent fromJson(String json) {
        Map<String, String> m = JsonSupport.parse(json);
        return new WithdrawalEvent(
                require(m, "transactionId"),
                require(m, "accountReference"),
                m.getOrDefault("transactionType", TYPE_WITHDRAWAL),
                Long.parseLong(m.getOrDefault("amount", "0")),
                require(m, "timestamp"),
                m.getOrDefault("status", STATUS_SUCCESS));
    }

    private static String require(Map<String, String> m, String key) {
        String v = m.get(key);
        if (v == null) {
            throw new IllegalArgumentException("Missing required field '" + key + "' in event JSON");
        }
        return v;
    }

    @Override
    public String toString() {
        return "WithdrawalEvent{"
                + "transactionId='" + transactionId + '\''
                + ", accountReference='" + accountReference + '\''
                + ", transactionType='" + transactionType + '\''
                + ", amount=" + amount
                + ", timestamp='" + timestamp + '\''
                + ", status='" + status + '\''
                + '}';
    }
}
