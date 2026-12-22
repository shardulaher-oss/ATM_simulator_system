# ATM_Simulator_System

Designed to simulate the functionalities of an Automated Teller Machine (ATM) with a focus on providing a comprehensive set of CRUD operations.

**Tech stack:** Core Java 17 · Swing/AWT (UI) · JDBC · MySQL · NetBeans/Ant project · Apache Kafka (event-driven withdrawals).

## What the project does

A desktop ATM app. A user signs up (3-page form) or logs in with a card number and PIN, then reaches a transaction dashboard. From there they can **deposit**, **withdraw**, take **fast cash**, view a **balance enquiry** or **mini statement**, and **change their PIN**. Every transaction is stored in a MySQL `bank` table, and the balance is computed by summing those rows.

On top of this, a **successful withdrawal publishes an event to Apache Kafka** (`transaction-events`). Two independent consumers react to it separately — one notifies the customer, the other writes an audit record to a separate audit database. The existing UI and database logic are unchanged; Kafka is layered on top. Full details in **[KAFKA_INTEGRATION.md](KAFKA_INTEGRATION.md)**.

## Files — what each one does

### Core ATM (Swing UI + JDBC), in `atm_simulator_system/src/atm_simulator_system/`

| File | Responsibility |
|------|----------------|
| `Login.java` | Entry screen; validates card number + PIN against the `login` table, routes to the dashboard or to signup. |
| `SignupOne.java` | Signup page 1 — personal details (name, DOB, gender, address, …). |
| `Signuptwo.java` | Signup page 2 — additional details (religion, category, income, PAN, Aadhaar, …). |
| `Signupthree.java` | Signup page 3 — account type and services; generates the card number + PIN and creates the `login` record. |
| `Transactions.java` | Main dashboard; buttons that open each operation screen. |
| `Deposit.java` | Deposit screen; validates the amount and inserts a deposit row into `bank`. |
| `Withdrawal.java` | Withdrawal screen; validates amount (Rs. 1–10,000), checks balance, inserts the row, then **publishes a Kafka withdrawal event**. |
| `FastCash.java` | Quick withdrawal of a fixed amount (100 / 500 / 1000 / …) with the same balance check. |
| `BalanceEnquiry.java` | Shows the current account balance. |
| `MiniStatement.java` | Lists the account's transaction history and total balance. |
| `PinChange.java` | Changes the PIN across the `bank`, `login` and `signupthree` tables. |
| `Conn.java` | Creates the shared MySQL JDBC connection and statement used by every screen. |

### Kafka integration (same package)

| File | Responsibility |
|------|----------------|
| `WithdrawalEvent.java` | Immutable withdrawal event (txn id, masked account reference, type, amount, timestamp, status) with JSON (de)serialization — never carries the PIN. |
| `JsonSupport.java` | Tiny dependency-free JSON serializer/parser for the flat event schema. |
| `KafkaConfig.java` | Central Kafka settings — topic name, consumer group ids, configurable broker address, producer/consumer properties. |
| `KafkaProducerService.java` | One shared, thread-safe producer that publishes events asynchronously and never blocks or fails a withdrawal. |
| `NotificationConsumer.java` | Independent consumer (group `atm-notification-group`) that reads events and triggers notifications. |
| `NotificationService.java` | Notification logic, decoupled from Kafka; mock console message now, swappable for real SMS/Email. |
| `AuditConsumer.java` | Independent consumer (group `atm-audit-group`) that reads the same events and writes audit records, with retry on DB failure. |
| `AuditService.java` | JDBC writes into the separate `atmauditdb`, idempotent via a unique transaction id. |

### Configuration, build & infrastructure

| Path | Responsibility |
|------|----------------|
| `atm_simulator_system/nbproject/`, `build.xml`, `manifest.mf` | NetBeans/Ant build configuration and classpath. |
| `atm_simulator_system/lib/` | Dependency JARs (Kafka, slf4j, MySQL driver) — fetched by `download-deps.sh` / `download-deps.ps1`, not committed. |
| `docker-compose.yml` | Local single-node Apache Kafka broker (KRaft mode) for development. |
| `sql/audit_db.sql` | Creates the separate audit database and table (`atmauditdb.transaction_audit`). |
| `KAFKA_INTEGRATION.md` | Architecture, setup, run commands, test scenarios, and reliability notes for the Kafka integration. |

## Database

- **`atmsimulatorsystem`** (operational): tables `login`, `bank`, `signup`, `signuptwo`, `signupthree`.
- **`atmauditdb`** (audit): table `transaction_audit`, written only by the audit consumer.
