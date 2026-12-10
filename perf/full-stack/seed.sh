#!/usr/bin/env bash
# 로컬 loadtest-mysql에 시험 사용자·사찰·프로그램·회차·약관을 넣고, 예약 사본이 Kafka 이벤트로 채워지는지 기다린다.
# 비밀값은 $LOCAL_STACK/env/secrets.env에서만 읽는다. 여러 번 실행해도 같은 상태로 돌아간다(측정 예약은 reset.sh로 지움).
#
#   perf/full-stack/seed.sh            # 기본 2만 명
#   USERS=200 perf/full-stack/seed.sh
#   SEED_SCALE=large perf/full-stack/seed.sh                    # 조회 전용 큰 카탈로그(사찰 1,000·프로그램 약 1만·회차 약 10만)
#   SEED_SCALE=large DROP_LARGE=true perf/full-stack/seed.sh    # 큰 카탈로그 삭제 (전체 흐름 측정 전)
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

# 조회 전용 측정용 큰 카탈로그. 사용자·약관·작은 시드는 그대로 두고 outbox 없이 프로그램 서비스 DB에만 넣는다
if [[ "${SEED_SCALE:-small}" == "large" ]]; then
	SEED_SCALE=large python3 "$HERE/seed/generate-seed.py" "$OUT_DIR"
	if [[ "${DROP_LARGE:-false}" == "true" ]]; then
		mysql_root nirvana_program < "$OUT_DIR/drop-large.sql"
		echo "[seed] 큰 카탈로그 삭제 완료"
		exit 0
	fi
	started=$SECONDS
	mysql_root nirvana_program < "$OUT_DIR/catalog-large.sql" > /dev/null
	mysql_root -N -e "SELECT
	  (SELECT COUNT(*) FROM nirvana_temple.temples WHERE uuid LIKE '1a000000-%'),
	  (SELECT COUNT(*) FROM nirvana_program.programs WHERE uuid LIKE '1c000000-%'),
	  (SELECT COUNT(*) FROM nirvana_program.programSchedules s JOIN nirvana_program.programs p ON p.id = s.programId
	    WHERE p.uuid LIKE '1c000000-%')" | awk -v s=$((SECONDS - started)) '{printf "[seed] 큰 카탈로그 사찰/프로그램/회차: %s/%s/%s (%d초)\n", $1, $2, $3, s}'
	mysql_root -N -e "SELECT table_schema, ROUND(SUM(data_length + index_length) / 1048576, 1) FROM information_schema.tables
	  WHERE table_schema IN ('nirvana_temple', 'nirvana_program') GROUP BY table_schema" | awk '{printf "[seed] %s %sMB\n", $1, $2}'
	exit 0
fi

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
