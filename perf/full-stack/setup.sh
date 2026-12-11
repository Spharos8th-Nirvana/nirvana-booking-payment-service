#!/usr/bin/env bash
# 처음 한 번: 로컬 전용 비밀값 생성 → loadtest-* 컨테이너 → 팀 DDL·계정 → 첫 기동(Hibernate update로 빠진 칸 보충) → enum 보정 → 시드.
# 비밀값은 $LOCAL_STACK/env/secrets.env에만 만들고 화면에 출력하지 않는다. 사용자 기존 컨테이너는 건드리지 않는다.
#
#   perf/full-stack/build-all.sh && perf/full-stack/setup.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
HERE="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
BOOKING_DIR="${BOOKING_DIR:-$(cd "$SCRIPT_DIR/../.." && pwd)}"
SCHEMA_DIR="${SCHEMA_DIR:-$HOME/nirvana/nirvana-app/db/schema}"
ENV_DIR="$HERE/env"
mkdir -p "$ENV_DIR"

# 1. 로컬 전용 비밀값 (없을 때만 만든다)
if [[ ! -f "$ENV_DIR/secrets.env" ]]; then
	(
		umask 077
		cd "$ENV_DIR"
		openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem 2> /dev/null
		openssl pkey -in jwt-private.pem -pubout -out jwt-public.pem
		oneline() { awk 'BEGIN{ORS="\\n"}{print}' "$1"; }
		rnd() { openssl rand -hex "$1"; }
		cat > secrets.env << EOF
# 로컬 부하 테스트 전용 값. 커밋·공유 금지.
MYSQL_ROOT_PASSWORD=$(rnd 16)
AUTH_DB_USERNAME=lt_auth_$(rnd 4)
AUTH_DB_PASSWORD=$(rnd 16)
MEMBER_DB_USERNAME=lt_member_$(rnd 4)
MEMBER_DB_PASSWORD=$(rnd 16)
PROGRAM_DB_USERNAME=lt_program_$(rnd 4)
PROGRAM_DB_PASSWORD=$(rnd 16)
BOOKING_DB_USERNAME=lt_booking_$(rnd 4)
BOOKING_DB_PASSWORD=$(rnd 16)
INTERNAL_TOKEN_SECRET=$(rnd 32)
JWT_KID=loadtest-$(rnd 4)
TEST_USER_PASSWORD=Lt!$(rnd 8)a
JWT_PRIVATE_KEY="$(oneline jwt-private.pem)"
JWT_PUBLIC_KEY="$(oneline jwt-public.pem)"
EOF
	)
	echo "[setup] 비밀값 생성: $ENV_DIR/secrets.env"
fi
set -a
# shellcheck disable=SC1091
source "$ENV_DIR/secrets.env"
set +a

# 2. 컨테이너 (MySQL 13320, Redis 16390, Kafka 단일 브로커 19092). 사용자 msa-kafka와 토픽이 섞이지 않게 Kafka도 따로 둔다
exists() { docker ps -a --format '{{.Names}}' | grep -qx "$1"; }
exists loadtest-mysql || docker run -d --name loadtest-mysql -p 127.0.0.1:13320:3306 \
	-e MYSQL_ROOT_PASSWORD="$MYSQL_ROOT_PASSWORD" mysql:8.4 --max-connections=1000 > /dev/null
exists loadtest-redis || docker run -d --name loadtest-redis -p 127.0.0.1:16390:6379 redis:7-alpine > /dev/null
exists loadtest-kafka || docker run -d --name loadtest-kafka -p 127.0.0.1:19092:19092 \
	-e KAFKA_NODE_ID=1 -e KAFKA_PROCESS_ROLES=broker,controller \
	-e KAFKA_LISTENERS=PLAINTEXT://:9092,CONTROLLER://:9093,EXTERNAL://:19092 \
	-e KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://loadtest-kafka:9092,EXTERNAL://localhost:19092 \
	-e KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT,EXTERNAL:PLAINTEXT \
	-e KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER -e KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093 \
	-e KAFKA_INTER_BROKER_LISTENER_NAME=PLAINTEXT -e KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 \
	-e KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR=1 -e KAFKA_TRANSACTION_STATE_LOG_MIN_ISR=1 \
	-e KAFKA_NUM_PARTITIONS=3 -e KAFKA_AUTO_CREATE_TOPICS_ENABLE=true -e KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS=0 \
	apache/kafka:3.9.1 > /dev/null
for c in loadtest-mysql loadtest-redis loadtest-kafka; do docker start "$c" > /dev/null; done

mysql_root() { docker exec -i -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysql -uroot "$@"; }
for _ in $(seq 1 60); do mysql_root -e 'SELECT 1' > /dev/null 2>&1 && break; sleep 2; done

# 3. 팀 DDL (스키마가 없을 때만) + 프로그램·예약 레포의 추가 SQL + 서비스별 계정
if [[ -z "$(mysql_root -N -e "SHOW DATABASES LIKE 'nirvana_booking'")" ]]; then
	for f in 01_auth 02_member 04_temple 05_program 06_passport 07_booking 08_payment; do
		mysql_root < "$SCHEMA_DIR/$f.sql"
	done
	# 프로그램·사찰 레포 docs/sql (빈 DB라 backfill은 실패해도 된다)
	for f in "$HERE"/nirvana-program-temple-service/docs/sql/*.sql; do mysql_root < "$f" 2> /dev/null || true; done
	for f in "$BOOKING_DIR"/db/migrations/*.sql; do mysql_root nirvana_booking < "$f" 2> /dev/null || true; done
	echo "[setup] 팀 DDL 적용"
fi
mysql_root << SQL
CREATE USER IF NOT EXISTS '$AUTH_DB_USERNAME'@'%' IDENTIFIED BY '$AUTH_DB_PASSWORD';
CREATE USER IF NOT EXISTS '$MEMBER_DB_USERNAME'@'%' IDENTIFIED BY '$MEMBER_DB_PASSWORD';
CREATE USER IF NOT EXISTS '$PROGRAM_DB_USERNAME'@'%' IDENTIFIED BY '$PROGRAM_DB_PASSWORD';
CREATE USER IF NOT EXISTS '$BOOKING_DB_USERNAME'@'%' IDENTIFIED BY '$BOOKING_DB_PASSWORD';
GRANT ALL ON nirvana_auth.* TO '$AUTH_DB_USERNAME'@'%';
GRANT ALL ON nirvana_member.* TO '$MEMBER_DB_USERNAME'@'%';
GRANT ALL ON nirvana_temple.* TO '$PROGRAM_DB_USERNAME'@'%';
GRANT ALL ON nirvana_program.* TO '$PROGRAM_DB_USERNAME'@'%';
GRANT ALL ON nirvana_passport.* TO '$PROGRAM_DB_USERNAME'@'%';
GRANT ALL ON nirvana_booking.* TO '$BOOKING_DB_USERNAME'@'%';
GRANT ALL ON nirvana_payment.* TO '$BOOKING_DB_USERNAME'@'%';
FLUSH PRIVILEGES;
SQL

# 4. 첫 기동: 팀 DDL에 없는 칸·테이블을 Hibernate update로 채운 뒤 끈다
SCHEMA_UPDATE=true "$SCRIPT_DIR/start.sh"
"$SCRIPT_DIR/stop.sh"
# 5. update가 못 고치는 enum 값 보정
mysql_root < "$SCRIPT_DIR/sql/schema-fixes.sql"
echo "[setup] 스키마 보정 완료"

# 6. 기동 후 시드 (예약 사본은 Kafka 이벤트로 채워진다)
"$SCRIPT_DIR/start.sh"
"$SCRIPT_DIR/seed.sh"
echo "[setup] 완료. 서비스는 떠 있습니다. 끄려면 perf/full-stack/stop.sh"
