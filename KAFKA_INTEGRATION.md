# Apache Kafka Integration — ATM Simulator System

This document describes the event-driven architecture added to the existing ATM
Simulator. A **successful withdrawal** now publishes **one** event to a Kafka
topic, and **two independent consumers** react to it with separate
responsibilities:

- **Notification consumer** → notifies the customer.
- **Audit consumer** → writes an audit record to a separate audit database.

Nothing about the existing Swing UI, the JDBC/MySQL logic, or the build type
(Java 17 + Ant/NetBeans) was replaced. Kafka was layered on top.

---

## 1. Updated project structure

```
ATM_simulator_system/
├─ docker-compose.yml                     # Local Kafka broker (KRaft mode)
├─ KAFKA_INTEGRATION.md                   # This document
├─ sql/
│  └─ audit_db.sql                        # Audit database + table (atmauditdb)
└─ atm_simulator_system/                  # NetBeans/Ant Java project
   ├─ build.xml, manifest.mf, nbproject/  # (existing) build config
   ├─ lib/                                # dependency JARs (fetched, not committed)
   │  ├─ download-deps.sh / .ps1          # fetch kafka-clients, slf4j, mysql driver
   │  ├─ .gitignore                       # ignores *.jar
   │  └─ README.md
   └─ src/atm_simulator_system/
      ├─ Login.java  Transactions.java  Deposit.java  FastCash.java            (existing)
      ├─ BalanceEnquiry.java  MiniStatement.java  PinChange.java  Conn.java    (existing)
      ├─ SignupOne.java  Signuptwo.java  Signupthree.java                      (existing)
      ├─ Withdrawal.java                  # MODIFIED: publishes an event after commit
      │
      ├─ WithdrawalEvent.java             # NEW: immutable event + JSON (de)serialization
      ├─ JsonSupport.java                 # NEW: tiny dependency-free JSON codec
      ├─ KafkaConfig.java                 # NEW: topic, groups, broker, producer/consumer props
      ├─ KafkaProducerService.java        # NEW: shared async producer (never blocks the UI)
      ├─ NotificationConsumer.java        # NEW: consumer (group atm-notification-group)
      ├─ NotificationService.java         # NEW: notification logic (mock console channel)
      ├─ AuditConsumer.java               # NEW: consumer (group atm-audit-group)
      └─ AuditService.java                # NEW: JDBC audit writes (idempotent)
```

### What each new class does

| Class | Responsibility |
|-------|----------------|
| `WithdrawalEvent` | Immutable value object for a withdrawal. Carries a **masked** account reference — never the PIN. `toJson()` / `fromJson()`. |
| `JsonSupport` | Minimal JSON serializer/parser for flat objects, so no JSON library is needed. |
| `KafkaConfig` | Single source of truth: topic name `transaction-events`, consumer group ids, configurable broker address, tuned producer/consumer `Properties`. |
| `KafkaProducerService` | One shared, thread-safe producer. Publishes **asynchronously on a background thread** and swallows/ logs all errors, so Kafka can never block or fail a withdrawal. |
| `NotificationConsumer` | Standalone process, group `atm-notification-group`. Reads events, hands successful withdrawals to `NotificationService`. |
| `NotificationService` | Builds and "sends" the customer message. Mock = console log; swap in SMS/Email later without touching the consumer. |
| `AuditConsumer` | Standalone process, group `atm-audit-group`. Reads the **same** events independently and hands them to `AuditService`. |
| `AuditService` | JDBC insert into `atmauditdb.transaction_audit`. Idempotent via a `UNIQUE(transaction_id)` constraint. |

---

## 2. Event schema

Kafka record **key** = masked account reference. **Value** = JSON:

```json
{
  "transactionId": "0f1e...uuid",
  "accountReference": "XXXXXXXXXXXX4194",
  "transactionType": "WITHDRAWAL",
  "amount": 2000,
  "timestamp": "2026-12-22T10:15:30.123Z",
  "status": "SUCCESS"
}
```

The PIN is never included, logged, or published.

---

## 3. Dependencies

The project predates any dependency manager, so JARs live in `atm_simulator_system/lib/`
and are fetched by a script (not committed to git):

```bash
cd atm_simulator_system/lib
./download-deps.sh                                  # macOS / Linux / Git Bash
# or on Windows PowerShell:
powershell -ExecutionPolicy Bypass -File .\download-deps.ps1
```

This downloads from Maven Central:

- `kafka-clients-3.9.0.jar`
- `slf4j-api-1.7.36.jar`, `slf4j-simple-1.7.36.jar` (logging)
- `mysql-connector-j-8.0.33.jar` (used by the Audit consumer)

`nbproject/project.properties` was updated to add `kafka-clients`, `slf4j-api`
and `slf4j-simple` to the compile/run classpath (via `lib/`). The existing
`jcalendar` and MySQL references for the Swing UI were left unchanged.

> **Java version:** compiled and run with `--release 17`; the project stays on
> Java 17. (kafka-clients 3.9 also runs fine on newer JDKs.)

---

## 4. Start / stop Kafka

Single-node Kafka in **KRaft mode** (no ZooKeeper) via Docker Compose. Run from
the repository root:

```bash
docker compose up -d                 # start the broker (localhost:9092)
docker compose logs -f kafka         # watch broker logs
docker compose down                  # stop (keeps data volume)
docker compose down -v               # stop and wipe data
```

The topic auto-creates on first publish. To create it explicitly (e.g. with 3
partitions):

```bash
docker exec atm-kafka /opt/kafka/bin/kafka-topics.sh \
  --create --if-not-exists --topic transaction-events \
  --bootstrap-server localhost:9092 --partitions 3 --replication-factor 1

# describe it:
docker exec atm-kafka /opt/kafka/bin/kafka-topics.sh \
  --describe --topic transaction-events --bootstrap-server localhost:9092
```

Inspect raw events on the topic at any time:

```bash
docker exec atm-kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --topic transaction-events --bootstrap-server localhost:9092 --from-beginning
```

The broker address is configurable without code changes via either
`-Dkafka.bootstrap.servers=host:port` or the `KAFKA_BOOTSTRAP_SERVERS`
environment variable (default `localhost:9092`).

---

## 5. Set up the audit database

The audit store is a **separate** database from the operational one. Apply once:

```bash
mysql -u root -p < sql/audit_db.sql
```

This creates `atmauditdb.transaction_audit` with `UNIQUE(transaction_id)`.
`AuditService` defaults to `jdbc:mysql://localhost:3306/atmauditdb` with user
`root` and an empty password (matching the project's `Conn.java`). Override with
`AUDIT_DB_URL`, `AUDIT_DB_USER`, `AUDIT_DB_PASSWORD` if your MySQL differs.

---

## 6. Run the application and the consumers

Build the project first (NetBeans **Clean & Build**, or compile `src` to
`build/classes`). Then, in **three terminals**:

> Classpath separator is `;` on Windows and `:` on macOS/Linux. Examples below
> use `;` (Windows). `lib/*` is expanded by the JVM.

**Terminal 1 — Notification consumer**
```bash
cd atm_simulator_system
java -cp "build/classes;lib/*" -Dorg.slf4j.simpleLogger.defaultLogLevel=warn \
  atm_simulator_system.NotificationConsumer
```

**Terminal 2 — Audit consumer**
```bash
cd atm_simulator_system
java -cp "build/classes;lib/*" -Dorg.slf4j.simpleLogger.defaultLogLevel=warn \
  atm_simulator_system.AuditConsumer
```

**Terminal 3 — the ATM app** (or just press Run in NetBeans)
```bash
cd atm_simulator_system
java -cp "build/classes;lib/*;<path-to-jcalendar.jar>;<path-to-mysql-connector.jar>" \
  atm_simulator_system.Login
```

Log in, choose **Withdrawal**, withdraw an amount, and watch both consumer
terminals react.

---

## 7. End-to-end flow

```
┌────────────┐   1. validate + check balance
│  Swing UI  │   2. INSERT INTO bank (...)         ┌──────────────┐
│ Withdrawal │ ─────────────── commit ───────────► │   MySQL      │
└─────┬──────┘                                     │ atmsimulator │
      │ 3. publish (async, off UI thread)          └──────────────┘
      ▼
┌──────────────────────┐   4. produce JSON
│ KafkaProducerService │ ───────────────────►  topic: transaction-events
└──────────────────────┘                              │
                               ┌──────────────────────┴───────────────────────┐
                 group=atm-notification-group                     group=atm-audit-group
                               │                                              │
                   ┌───────────▼──────────┐                      ┌────────────▼─────────┐
                   │ NotificationConsumer │                      │     AuditConsumer     │
                   │        ↓             │                      │          ↓            │
                   │ NotificationService  │                      │     AuditService      │
                   │ (console / SMS / …)  │                      │   INSERT INTO         │
                   └──────────────────────┘                      │   atmauditdb.audit    │
                                                                 └───────────────────────┘
```

1. User enters an amount in the existing Swing screen.
2. Existing validation runs (numeric, 1–10,000, sufficient balance).
3. The withdrawal row is inserted into the existing `bank` table and committed.
4. **Only then** a `WithdrawalEvent` is published to `transaction-events`,
   asynchronously — the UI returns to the transaction screen immediately and
   does not wait for notification or audit processing.
5. Both consumer groups receive the **same** event, independently.
6. Notification → customer message; Audit → a row in `atmauditdb`.
7. If the withdrawal fails (bad amount or insufficient balance), the code
   returns before the insert, so **no event is published**.

---

## 8. Reliability & error handling

| Requirement | How it is handled |
|-------------|-------------------|
| A committed withdrawal is never reversed because Kafka is down | Publishing happens **after** the DB commit, on a **background thread**, and every exception (including a missing Kafka JAR → `NoClassDefFoundError`) is caught and logged. The withdrawal always completes. |
| Publish failures are surfaced / retried | The producer uses `acks=all`, `enable.idempotence=true`, `retries=3`. Final delivery success/failure is logged in the send callback (`[KafkaProducer] published…` / `FAILED…`). |
| Offset management | Consumers use `enable.auto.commit=false` and `commitSync()` **only after** a record is processed → at-least-once delivery. |
| No duplicate audit entries | `UNIQUE(transaction_id)`; `AuditService` treats the duplicate-key violation as a safe no-op (returns "already audited"). |
| Resilience to temporary DB failure | On a DB error the `AuditConsumer` **rewinds** (`seek`) to the failed offset, does **not** commit, backs off, and retries on the next poll — nothing is dropped. |
| Resilience to a bad message | A record that can't be parsed is logged and skipped so it can't wedge the consumer forever. |
| No sensitive data leaked | Events and logs carry only a **masked** account reference; the PIN is never included or logged. |
| One consumer's failure doesn't trigger another withdrawal | Consumers only **read** events and write notifications/audit rows. They never touch the `bank` table and can never cause a withdrawal. Different consumer groups keep them fully independent. |

### Known limitation & future improvement (Outbox pattern)

Publishing happens **after** the MySQL commit. If the app crashes in the
instant between the commit and the publish, the withdrawal exists in `bank` but
its event is never produced (the classic dual-write problem). This is an
accepted trade-off for a demo and is intentionally kept simple.

A production-grade fix is the **Transactional Outbox pattern**: within the same
DB transaction as the withdrawal, insert a row into an `outbox` table; a
separate relay process reads the outbox and publishes to Kafka, marking rows as
sent. This makes the DB write and the "intent to publish" atomic, with
at-least-once publication. It was deliberately **not** implemented here to avoid
adding a relay process and more moving parts to a first integration.

---

## 9. Test scenarios

Start Kafka (§4), the audit DB (§5), and both consumers (§6) first.

**Test 1 — Successful withdrawal**
1. Withdraw Rs. 2000 in the UI.
2. Confirm the `bank` table has the new row (Mini Statement, or query MySQL).
3. Producer terminal/app logs `[KafkaProducer] published event …`.
4. Notification terminal logs `[NOTIFICATION] Dear Customer, your ATM withdrawal of Rs. 2000 was successful.`
5. Audit terminal logs `[AuditConsumer] audited txn …`.
6. `SELECT * FROM atmauditdb.transaction_audit;` shows the audit row.

**Test 2 — Insufficient balance**
1. Attempt to withdraw more than the balance.
2. UI shows "Insufficient Balance"; no `bank` insert.
3. **No** `[KafkaProducer] published…`, **no** notification, **no** audit row.

**Test 3 — Notification consumer down**
1. Stop the Notification consumer (Ctrl+C). Leave the Audit consumer running.
2. Withdraw again → the Audit consumer still audits the event (independent group).
3. Restart the Notification consumer → because its group committed offsets, it
   resumes from where it left off (and, being a fresh start with
   `auto.offset.reset=earliest`, a brand-new group would replay history).

**Test 4 — Audit consumer down**
1. Stop the Audit consumer. Leave the Notification consumer running.
2. Withdraw again → the Notification consumer still notifies.
3. Restart the Audit consumer → it resumes and writes any audit rows it missed;
   `UNIQUE(transaction_id)` prevents duplicates on any replay.

---

## 10. What was verified vs. what to run locally

Verified during development:
- The whole project **compiles** on Java 17 with the new classes.
- `WithdrawalEvent` JSON **round-trips** correctly (including odd spacing and escaping).
- `AuditService` **inserts** into a real MySQL and is **idempotent** on replay
  (verified against a throwaway database).

Run locally to see the full broker round-trip (needs Docker running):
- `docker compose up -d`, then the two consumers and the ATM app as in §6.
