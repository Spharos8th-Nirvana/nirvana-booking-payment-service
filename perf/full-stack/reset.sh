#!/usr/bin/env bash
# 측정으로 생긴 예약·결제 데이터를 지우고 회차 좌석을 0으로 되돌린다. loadtest-mysql·loadtest-redis 전용(모두 시험 데이터).
# 시드(사용자·사찰·프로그램·회차·약관)는 남긴다. Redis는 로그인 세션·요청 제한·좌석 키를 비운다.
set -euo pipefail
HERE="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
set -a
# shellcheck disable=SC1091
source "$HERE/env/secrets.env"
set +a

docker exec -i -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysql -uroot <<'SQL'
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE nirvana_booking.bookingTermsAgreements;
TRUNCATE TABLE nirvana_booking.bookingParticipants;
TRUNCATE TABLE nirvana_booking.bookingStatusHistories;
TRUNCATE TABLE nirvana_booking.bookings;
DELETE FROM nirvana_booking.outboxEvents;
TRUNCATE TABLE nirvana_payment.refundDetails;
TRUNCATE TABLE nirvana_payment.virtualAccounts;
TRUNCATE TABLE nirvana_payment.paymentTransactions;
TRUNCATE TABLE nirvana_payment.paymentTargets;
DELETE FROM nirvana_payment.outboxEvents;
SET FOREIGN_KEY_CHECKS = 1;
UPDATE nirvana_booking.scheduleInventory SET reservedCount = 0;
SQL
docker exec loadtest-redis redis-cli FLUSHALL > /dev/null
echo "초기화 완료: 예약·결제 데이터 삭제, 좌석 0, Redis 비움"
