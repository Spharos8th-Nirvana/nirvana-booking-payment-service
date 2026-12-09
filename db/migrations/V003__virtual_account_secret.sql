ALTER TABLE nirvana_payment.virtualAccounts
    MODIFY COLUMN depositorName VARCHAR(100) NOT NULL,
    ADD COLUMN secret VARCHAR(255) NULL COMMENT 'AES-256-GCM webhook secret, v1:iv:ciphertext';
