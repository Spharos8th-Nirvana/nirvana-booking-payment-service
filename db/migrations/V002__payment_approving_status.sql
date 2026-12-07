ALTER TABLE nirvana_payment.paymentTransactions
    MODIFY COLUMN status ENUM(
        'READY', 'APPROVING', 'WAITING_DEPOSIT', 'UNKNOWN', 'SUCCEEDED', 'FAILED', 'CANCELED',
        'EXPIRED', 'REQUESTED', 'WAITING_ACCOUNT', 'PROCESSING') NOT NULL;

ALTER TABLE nirvana_payment.paymentTransactions
    DROP CHECK CK_paymentTransactions_status_by_type;

ALTER TABLE nirvana_payment.paymentTransactions
    ADD CONSTRAINT CK_paymentTransactions_status_by_type CHECK (
        (transactionType = 'PAYMENT' AND status IN (
            'READY', 'APPROVING', 'WAITING_DEPOSIT', 'UNKNOWN', 'SUCCEEDED', 'FAILED', 'CANCELED', 'EXPIRED'))
        OR (transactionType = 'REFUND' AND status IN (
            'REQUESTED', 'WAITING_ACCOUNT', 'PROCESSING', 'UNKNOWN', 'SUCCEEDED', 'FAILED'))
    );
