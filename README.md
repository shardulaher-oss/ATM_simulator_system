# ATM_Simulator_System
Designed to simulate the functionalities of an Automated Teller Machine (ATM) with a focus on providing a comprehensive set of CRUD operations.

Core Java (Swing/AWT) + JDBC + MySQL, built as a NetBeans/Ant project.

## Event-driven withdrawals (Apache Kafka)

A successful withdrawal publishes an event to the Kafka topic `transaction-events`,
which two independent consumers handle separately: a **notification** consumer and an
**audit** consumer (writing to a separate audit database). The existing UI and
JDBC/MySQL logic are unchanged.

See **[KAFKA_INTEGRATION.md](KAFKA_INTEGRATION.md)** for the architecture, setup,
run commands, and test scenarios.
