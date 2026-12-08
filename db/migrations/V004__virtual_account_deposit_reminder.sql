ALTER TABLE nirvana_payment.virtualAccounts
    ADD COLUMN depositDueNotifiedAt DATETIME NULL,
    ADD INDEX IX_virtualAccounts_depositDue (depositDueNotifiedAt, dueDate);
