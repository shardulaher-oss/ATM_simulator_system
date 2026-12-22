package atm_simulator_system;

/**
 * Business logic for customer notifications.
 *
 * <p>Intentionally decoupled from Kafka so a real SMS/Email provider can be
 * dropped in later without touching the consumer. For now it logs the message
 * to the console — a working mock delivery channel.</p>
 */
public class NotificationService {

    /**
     * Notify the customer about a successful withdrawal.
     *
     * <p>To integrate a real provider, replace the console output below with an
     * SMS or Email client call. The method signature and the consumer stay the
     * same.</p>
     */
    public void notifyWithdrawal(WithdrawalEvent event) {
        String message = "Dear Customer, your ATM withdrawal of Rs. "
                + event.getAmount() + " was successful."
                + " (Account " + event.getAccountReference()
                + ", Txn " + event.getTransactionId() + ")";

        // Mock delivery channel — swap for a real SMS/Email gateway later.
        System.out.println("[NOTIFICATION] " + message);
    }
}
