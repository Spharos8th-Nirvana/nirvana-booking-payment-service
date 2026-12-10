#!/usr/bin/env bash
# 로컬 loadtest-mysql에 시험 사용자·사찰·프로그램·회차·약관을 넣고, 예약 사본이 Kafka 이벤트로 채워지는지 기다린다.
# 비밀값은 $LOCAL_STACK/env/secrets.env에서만 읽는다. 여러 번 실행해도 같은 상태로 돌아간다(측정 예약은 reset.sh로 지움).
#
#   perf/full-stack/seed.sh            # 기본 2만 명
#   USERS=200 perf/full-stack/seed.sh
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
LOCAL_STACK="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
OUT_DIR="$LOCAL_STACK/run/seed"
export USERS="${USERS:-20000}"
WAIT_SECONDS="${WAIT_SECONDS:-180}"

set -a
# shellcheck disable=SC1091
source "$LOCAL_STACK/env/secrets.env"
set +a

mysql_root() { docker exec -i -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysql -uroot "$@"; }

# BCrypt 해시는 실행할 때만 만든다. Spring BCryptPasswordEncoder와 같은 $2a$ 접두어로 바꾼다
PASSWORD_HASH="$(htpasswd -nbBC 10 x "$TEST_USER_PASSWORD" | cut -d: -f2 | sed 's/^\$2y\$/$2a$/')"
export PASSWORD_HASH
python3 "$HERE/seed/generate-seed.py" "$OUT_DIR"

echo "[seed] 사용자"
mysql_root < "$OUT_DIR/auth.sql"
echo "[seed] 약관"
mysql_root < "$OUT_DIR/booking.sql"
echo "[seed] 사찰·프로그램·회차 + outbox 이벤트"
mysql_root nirvana_temple < "$OUT_DIR/catalog.sql"

expected=$(mysql_root -N -e "SELECT
  (SELECT COUNT(*) FROM nirvana_temple.temples WHERE uuid LIKE '0a000000-%'),
  (SELECT COUNT(*) FROM nirvana_program.programs WHERE uuid LIKE '0c000000-%'),
  (SELECT COUNT(*) FROM nirvana_program.programSchedules WHERE uuid LIKE '0d000000-%')" | tr '\t' ' ')
echo "[seed] 원본 사찰/프로그램/회차: $expected"

echo "[seed] 예약 사본(templeGates/policyReferences/programReferences/scheduleInventory) 채워지기 대기"
deadline=$((SECONDS + WAIT_SECONDS))
while ((SECONDS < deadline)); do
	copies=$(mysql_root -N -e "SELECT
	  (SELECT COUNT(*) FROM nirvana_booking.templeGates WHERE templeUuid LIKE '0a000000-%'),
	  (SELECT COUNT(*) FROM nirvana_booking.policyReferences WHERE templeUuid LIKE '0a000000-%'),
	  (SELECT COUNT(*) FROM nirvana_booking.programReferences WHERE programUuid LIKE '0c000000-%'),
	  (SELECT COUNT(*) FROM nirvana_booking.scheduleInventory WHERE scheduleUuid LIKE '0d000000-%')" | tr '\t' ' ')
	read -r tg pr prg si <<< "$copies"
	read -r t p s <<< "$expected"
	if [[ "$tg" == "$t" && "$pr" == "$t" && "$prg" == "$p" && "$si" == "$s" ]]; then
		echo "[seed] 사본 완료: templeGates=$tg policyReferences=$pr programReferences=$prg scheduleInventory=$si"
		exit 0
	fi
	sleep 3
done
echo "[seed] 경고: ${WAIT_SECONDS}초 안에 사본이 다 채워지지 않았습니다: $copies (기대 $expected)" >&2
mysql_root -N -e "SELECT 'temple outbox', status, COUNT(*) FROM nirvana_temple.outboxEvents GROUP BY status
  UNION ALL SELECT 'program outbox', status, COUNT(*) FROM nirvana_program.outboxEvents GROUP BY status" >&2
exit 1
