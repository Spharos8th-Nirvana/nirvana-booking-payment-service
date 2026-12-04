CREATE DATABASE IF NOT EXISTS nirvana_payment
    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS nirvana_payment.paymentTransactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    uuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    bookingUuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    userUuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotencyKey VARCHAR(100) NOT NULL,
    transactionType ENUM('PAYMENT', 'REFUND') NOT NULL,
    amount INT NOT NULL,
    status ENUM(
        'READY', 'WAITING_DEPOSIT', 'UNKNOWN', 'SUCCEEDED', 'FAILED', 'CANCELED',
        'EXPIRED', 'REQUESTED', 'WAITING_ACCOUNT', 'PROCESSING'
    ) NOT NULL,
    pgProvider VARCHAR(30) NOT NULL DEFAULT 'TOSS_PAYMENTS',
    orderId VARCHAR(64),
    paymentKey VARCHAR(200),
    transactionKey VARCHAR(64),
    method ENUM('CARD', 'VIRTUAL_ACCOUNT') NOT NULL,
    failureCode VARCHAR(100),
    expiresAt DATETIME,
    approvedAt DATETIME,
    version INT NOT NULL DEFAULT 0,
    createdAt DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updatedAt DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY UK_paymentTransactions_uuid (uuid),
    UNIQUE KEY UK_paymentTransactions_booking_idempotency (bookingUuid, idempotencyKey),
    UNIQUE KEY UK_paymentTransactions_orderId (orderId),
    UNIQUE KEY UK_paymentTransactions_transactionKey (transactionKey),
    KEY IX_paymentTransactions_booking (bookingUuid, transactionType, status),
    CONSTRAINT CK_paymentTransactions_amount CHECK (amount >= 0),
    CONSTRAINT CK_paymentTransactions_status CHECK (
        (transactionType = 'PAYMENT' AND status IN (
            'READY', 'WAITING_DEPOSIT', 'UNKNOWN', 'SUCCEEDED', 'FAILED', 'CANCELED', 'EXPIRED'
        )) OR
        (transactionType = 'REFUND' AND status IN (
            'REQUESTED', 'WAITING_ACCOUNT', 'PROCESSING', 'UNKNOWN', 'SUCCEEDED', 'FAILED'
        ))
    )
) ENGINE = InnoDB;
