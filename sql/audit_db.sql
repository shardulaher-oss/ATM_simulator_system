-- ---------------------------------------------------------------------------
-- Audit database for the ATM Simulator Kafka integration.
--
-- This database is intentionally SEPARATE from the operational
-- `atmsimulatorsystem` database, so the audit trail is isolated from the
-- transactional system (different responsibility, written by the AuditConsumer).
--
-- Apply with:
--   mysql -u root -p < sql/audit_db.sql
-- ---------------------------------------------------------------------------

CREATE DATABASE IF NOT EXISTS atmauditdb;
USE atmauditdb;

CREATE TABLE IF NOT EXISTS transaction_audit (
    audit_id              BIGINT        NOT NULL AUTO_INCREMENT,
    transaction_id        VARCHAR(64)   NOT NULL,
    account_reference     VARCHAR(32)   NOT NULL,
    transaction_type      VARCHAR(20)   NOT NULL,
    amount                BIGINT        NOT NULL,
    transaction_timestamp VARCHAR(40)   NOT NULL,
    transaction_status    VARCHAR(20)   NOT NULL,
    audit_created_at      DATETIME      NOT NULL,
    PRIMARY KEY (audit_id),

    -- Idempotency: replaying the same Kafka event (at-least-once delivery)
    -- must never create a duplicate audit row.
    UNIQUE KEY uq_transaction_id (transaction_id)
);
