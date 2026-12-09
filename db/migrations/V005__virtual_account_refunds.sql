ALTER TABLE nirvana_payment.refundDetails
    MODIFY COLUMN accountNumber VARCHAR(255) NULL COMMENT 'AES-256-GCM refund account number',
    MODIFY COLUMN holderName VARCHAR(60) NULL;

SET @refund_attempt_ddl = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = 'nirvana_payment' AND TABLE_NAME = 'refundDetails' AND COLUMN_NAME = 'pgAttemptNo'),
    'DO 0',
    'ALTER TABLE nirvana_payment.refundDetails ADD COLUMN pgAttemptNo INT NOT NULL DEFAULT 0'
);
PREPARE refund_attempt_stmt FROM @refund_attempt_ddl;
EXECUTE refund_attempt_stmt;
DEALLOCATE PREPARE refund_attempt_stmt;
