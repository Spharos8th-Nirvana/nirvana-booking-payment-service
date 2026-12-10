-- 팀 DDL(nirvana-app/db/schema, 11/23)이 엔티티보다 오래돼 빠진 enum 값을 로컬 loadtest-mysql에만 맞춘다.
-- 빠진 칸·테이블은 setup-db.sh가 첫 기동 때 Hibernate update로 채운다(update는 enum 값을 고치지 않아 여기서 고친다).
SET NAMES utf8mb4;

-- 결제 거래 상태: 엔티티 TransactionStatus
ALTER TABLE nirvana_payment.paymentTransactions MODIFY `status` ENUM('READY', 'APPROVING', 'UNKNOWN', 'SUCCEEDED',
  'FAILED', 'CANCELED', 'EXPIRED', 'WAITING_DEPOSIT', 'WAITING_ACCOUNT', 'REQUESTED', 'PROCESSING') NOT NULL;

-- 사용자 계정 상태: 엔티티 UserAccount.Status (가입 직후 PENDING_REGISTRATION)
ALTER TABLE nirvana_auth.userAccounts MODIFY `status` ENUM('PENDING_REGISTRATION', 'ACTIVE', 'INACTIVE', 'SUSPENDED',
  'WITHDRAWN_PENDING', 'WITHDRAWN') NOT NULL;
