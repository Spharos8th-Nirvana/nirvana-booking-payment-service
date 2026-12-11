#!/usr/bin/env bash
# 로컬 부하 테스트용 전체 구성을 띄운다: 컨테이너(loadtest-*) → Eureka → 인증·회원·프로그램·예약 → 게이트웨이.
# 비밀값은 $LOCAL_STACK/env/secrets.env에서만 읽는다(커밋·공유 금지). 다른 서비스 레포는 읽기 전용이라 설정은 모두 실행 인자로 준다.
# 처음이면 setup.sh를 먼저 실행한다.
#
#   perf/full-stack/start.sh                    # 전부 기동
#   ONLY="booking" perf/full-stack/start.sh     # 일부만 다시 띄우기 (faketoss eureka auth member program booking gateway)
#   FAKE_TOSS=true BOOKING_JAR=<토스 주소 패치 jar> perf/full-stack/start.sh   # 결제 승인까지 잴 때 (가짜 토스)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
HERE="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
BOOKING_DIR="${BOOKING_DIR:-$(cd "$SCRIPT_DIR/../.." && pwd)}"
LOG_DIR="$HERE/logs"
RUN_DIR="$HERE/run"
SCHEMA_UPDATE="${SCHEMA_UPDATE:-false}"
ONLY="${ONLY:-faketoss eureka auth member program booking gateway}"
BOOKING_JAR="${BOOKING_JAR:-$BOOKING_DIR/build/libs/nirvana-booking-payment-service-0.0.1-SNAPSHOT.jar}"
# 가짜 토스: 켜면 예약·결제 앱의 토스 주소(payment.toss.base-url, 패치 jar에만 있는 설정)를 가짜 서버로 바꾼다
FAKE_TOSS="${FAKE_TOSS:-false}"
FAKE_TOSS_PORT="${FAKE_TOSS_PORT:-18090}"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-180}"
mkdir -p "$LOG_DIR" "$RUN_DIR"
# 서비스가 작업 폴더의 .env를 읽지 않게 이 폴더에서 띄운다
cd "$HERE"

set -a
# shellcheck disable=SC1091
source "$HERE/env/secrets.env"
set +a

MYSQL_HOST_PORT=13320
REDIS_HOST_PORT=16390
KAFKA="localhost:19092"
EUREKA_URL="http://localhost:8761/eureka/"

# 모든 서비스 공통: Eureka 등록(127.0.0.1), 로그 줄이기, 지표 노출
COMMON_ARGS=(
	"--eureka.client.enabled=true"
	"--eureka.client.service-url.defaultZone=$EUREKA_URL"
	"--eureka.instance.prefer-ip-address=true"
	"--eureka.instance.ip-address=127.0.0.1"
	"--eureka.client.registry-fetch-interval-seconds=5"
	"--eureka.instance.lease-renewal-interval-in-seconds=5"
	"--logging.level.root=WARN"
	"--logging.level.org.apache.kafka=ERROR"
	"--management.endpoints.web.exposure.include=health,metrics"
	"--management.endpoint.health.show-details=always"
	"--server.tomcat.mbeanregistry.enabled=true"
	"--spring.kafka.bootstrap-servers=$KAFKA"
	"--springdoc.api-docs.enabled=false"
	"--springdoc.swagger-ui.enabled=false"
)

JPA_UPDATE_ARGS=()
PROGRAM_SCHEMA_PROP=()
if [[ "$SCHEMA_UPDATE" == "true" ]]; then
	JPA_UPDATE_ARGS=("--spring.jpa.hibernate.ddl-auto=update")
	# 프로그램·사찰은 JPA 설정을 코드에서 고정하므로 JPA 표준 속성(시스템 속성)으로 넣는다
	PROGRAM_SCHEMA_PROP=("-Djakarta.persistence.schema-generation.database.action=update")
fi

ensure_containers() {
	for c in loadtest-mysql loadtest-redis loadtest-kafka; do
		if ! docker ps --format '{{.Names}}' | grep -qx "$c"; then
			docker start "$c" > /dev/null
			echo "컨테이너 시작: $c"
		fi
	done
	for _ in $(seq 1 60); do
		docker exec -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysqladmin -uroot ping > /dev/null 2>&1 && return 0
		sleep 1
	done
	echo "MySQL이 준비되지 않았습니다." >&2
	exit 1
}

# 이름, 포트, 헬스 경로, jar, JVM 옵션..., -- , 앱 인자...
launch() {
	local name=$1 port=$2 jar=$3
	shift 3
	if [[ -f "$RUN_DIR/$name.pid" ]] && kill -0 "$(cat "$RUN_DIR/$name.pid")" 2> /dev/null; then
		echo "$name 이미 실행 중 (pid $(cat "$RUN_DIR/$name.pid"))"
		return 0
	fi
	if lsof -nP -iTCP:"$port" -sTCP:LISTEN > /dev/null 2>&1; then
		echo "포트 $port 가 이미 사용 중입니다($name). 다른 프로그램을 끄고 다시 실행하세요." >&2
		exit 1
	fi
	local jvm=() app=()
	while [[ $# -gt 0 && "$1" != "--" ]]; do jvm+=("$1"); shift; done
	[[ $# -gt 0 ]] && shift
	app=("$@")
	# 실험용 추가 인자: EXTRA_BOOKING_ARGS="--spring.datasource.hikari.maximum-pool-size=20" 처럼 서비스별로 넣는다
	local extra_var
	extra_var="EXTRA_$(echo "$name" | tr '[:lower:]' '[:upper:]')_ARGS"
	# shellcheck disable=SC2206
	[[ -n "${!extra_var:-}" ]] && app+=(${!extra_var})
	if [[ "$jar" == *.jar ]]; then
		nohup java "${jvm[@]}" -jar "$jar" "${app[@]}" > "$LOG_DIR/$name.log" 2>&1 &
	else
		# 자바가 아닌 프로그램(가짜 토스): jar 자리에 실행 파일, -- 뒤에 인자
		FAKE_TOSS_PORT="$FAKE_TOSS_PORT" nohup "$jar" "${app[@]}" > "$LOG_DIR/$name.log" 2>&1 &
	fi
	echo $! > "$RUN_DIR/$name.pid"
	echo "$name 시작 (pid $!, port $port)"
}

wait_health() {
	local name=$1 url=$2
	local deadline=$((SECONDS + HEALTH_TIMEOUT))
	while ((SECONDS < deadline)); do
		if curl -sf "$url" 2> /dev/null | grep -q '"status":"UP"'; then
			echo "$name UP"
			return 0
		fi
		if ! kill -0 "$(cat "$RUN_DIR/$name.pid")" 2> /dev/null; then
			echo "$name 프로세스가 종료됐습니다. $LOG_DIR/$name.log 확인" >&2
			tail -30 "$LOG_DIR/$name.log" >&2
			exit 1
		fi
		sleep 2
	done
	echo "$name 헬스 확인 시간 초과 ($url)" >&2
	exit 1
}

wants() { [[ " $ONLY " == *" $1 "* ]]; }

ensure_containers

if wants faketoss && [[ "$FAKE_TOSS" == "true" ]]; then
	launch faketoss "$FAKE_TOSS_PORT" python3 -- "$HERE/fake-toss/fake_toss.py"
	for _ in $(seq 1 20); do curl -sf "http://127.0.0.1:$FAKE_TOSS_PORT/__stats" > /dev/null && { echo "faketoss UP"; break; }; sleep 0.5; done
fi

if wants eureka; then
	launch eureka 8761 "$HERE/nirvana-eureka-service/build/libs/eureka-0.0.1-SNAPSHOT.jar" \
		-Xmx256m -- "--logging.level.root=WARN"
	wait_health eureka "http://localhost:8761/actuator/health" 2> /dev/null || {
		# Eureka에 actuator가 없으면 대시보드 응답으로 확인한다
		for _ in $(seq 1 60); do curl -sf http://localhost:8761/ > /dev/null && { echo "eureka UP"; break; }; sleep 2; done
	}
fi

DB="jdbc:mysql://127.0.0.1:$MYSQL_HOST_PORT"
UTC_OPTS="connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8"

if wants auth; then
	launch auth 8081 "$HERE/nirvana-auth-service/build/libs/nirvana-auth-service-0.0.1-SNAPSHOT.jar" \
		-Xmx512m -Duser.timezone=UTC -- \
		"${COMMON_ARGS[@]}" ${JPA_UPDATE_ARGS[@]+"${JPA_UPDATE_ARGS[@]}"} \
		"--spring.profiles.active=local" \
		"--spring.datasource.url=$DB/nirvana_auth?$UTC_OPTS" \
		"--spring.datasource.username=$AUTH_DB_USERNAME" \
		"--spring.datasource.password=$AUTH_DB_PASSWORD" \
		"--spring.data.redis.host=127.0.0.1" "--spring.data.redis.port=$REDIS_HOST_PORT" \
		"--auth.jwt.key-id=$JWT_KID" "--auth.jwt.private-key=$JWT_PRIVATE_KEY" \
		"--auth.member.base-url=http://127.0.0.1:8082" \
		"--management.health.mail.enabled=false"
fi

if wants member; then
	launch member 8082 "$HERE/nirvana-member-service/build/libs/nirvana-member-service-0.0.1-SNAPSHOT.jar" \
		-Xmx384m -Duser.timezone=UTC -- \
		"${COMMON_ARGS[@]}" ${JPA_UPDATE_ARGS[@]+"${JPA_UPDATE_ARGS[@]}"} \
		"--spring.profiles.active=local" \
		"--spring.datasource.url=$DB/nirvana_member" \
		"--spring.datasource.username=$MEMBER_DB_USERNAME" \
		"--spring.datasource.password=$MEMBER_DB_PASSWORD" \
		"--member.auth.base-url=http://127.0.0.1:8081"
fi

if wants program; then
	PDB_OPTS="serverTimezone=Asia/Seoul&characterEncoding=UTF-8"
	launch program 8084 "$HERE/nirvana-program-temple-service/build/libs/app.jar" \
		-Xmx512m -Duser.timezone=UTC ${PROGRAM_SCHEMA_PROP[@]+"${PROGRAM_SCHEMA_PROP[@]}"} -- \
		"${COMMON_ARGS[@]}" \
		"--spring.profiles.active=local" \
		"--nirvana.datasource.temple.jdbc-url=$DB/nirvana_temple?$PDB_OPTS" \
		"--nirvana.datasource.temple.username=$PROGRAM_DB_USERNAME" \
		"--nirvana.datasource.temple.password=$PROGRAM_DB_PASSWORD" \
		"--nirvana.datasource.program.jdbc-url=$DB/nirvana_program?$PDB_OPTS" \
		"--nirvana.datasource.program.username=$PROGRAM_DB_USERNAME" \
		"--nirvana.datasource.program.password=$PROGRAM_DB_PASSWORD" \
		"--nirvana.datasource.passport.jdbc-url=$DB/nirvana_passport?$PDB_OPTS" \
		"--nirvana.datasource.passport.username=$PROGRAM_DB_USERNAME" \
		"--nirvana.datasource.passport.password=$PROGRAM_DB_PASSWORD" \
		"--nirvana.events.replication-factor=1" \
		"--nirvana.member.base-url=http://127.0.0.1:8082"
fi

if wants booking; then
	TOSS_ARGS=("--payment.toss.secret-key=")
	if [[ "$FAKE_TOSS" == "true" ]]; then
		# 패치 jar인지 확인한다. 아니면 승인 요청이 진짜 토스로 나갈 수 있어 멈춘다
		adapter_strings=$(unzip -p "$BOOKING_JAR" \
			'BOOT-INF/classes/com/nirvana/bookingpayment/payment/adapter/out/toss/TossCardPaymentAdapter.class' | strings || true)
		if [[ "$adapter_strings" != *'payment.toss.base-url'* ]]; then
			echo "BOOKING_JAR에 payment.toss.base-url 설정이 없습니다(토스 주소 패치 jar 아님): $BOOKING_JAR" >&2
			exit 1
		fi
		# 더미 테스트 키(test_ 접두어만 맞춤). 진짜 토스로 가면 인증 실패로 승인이 모두 실패한다
		TOSS_ARGS=("--payment.toss.base-url=http://127.0.0.1:$FAKE_TOSS_PORT" "--payment.toss.secret-key=test_sk_fake_local_only")
	fi
	launch booking 8083 "$BOOKING_JAR" \
		-Xmx768m -Duser.timezone=UTC -- \
		"${COMMON_ARGS[@]}" ${JPA_UPDATE_ARGS[@]+"${JPA_UPDATE_ARGS[@]}"} \
		"--spring.profiles.active=local" \
		"--spring.datasource.url=$DB/nirvana_booking?$UTC_OPTS" \
		"--spring.datasource.username=$BOOKING_DB_USERNAME" \
		"--spring.datasource.password=$BOOKING_DB_PASSWORD" \
		"--spring.jpa.show-sql=false" \
		"--logging.level.com.nirvana.bookingpayment.global.exception=ERROR" \
		"--spring.data.redis.host=127.0.0.1" "--spring.data.redis.port=$REDIS_HOST_PORT" \
		"--booking.member.base-url=http://127.0.0.1:8082" \
		"--booking.payment.base-url=http://127.0.0.1:8083" \
		"${TOSS_ARGS[@]}" \
		"--payment.toss.webhook-security-key="
fi

if wants gateway; then
	launch gateway 8000 "$HERE/nirvana-gateway-service/build/libs/gateway-custom.jar" \
		-Xmx512m -- \
		"--spring.profiles.active=local" \
		"--spring.cloud.config.enabled=false" \
		"--eureka.client.service-url.defaultZone=$EUREKA_URL" \
		"--eureka.instance.prefer-ip-address=true" \
		"--eureka.instance.ip-address=127.0.0.1" \
		"--eureka.client.registry-fetch-interval-seconds=5" \
		"--logging.level.root=WARN" \
		"--management.endpoints.web.exposure.include=health,metrics" \
		"--spring.data.redis.host=127.0.0.1" "--spring.data.redis.port=$REDIS_HOST_PORT" \
		"--gateway.jwt.public-keys[0].kid=$JWT_KID" \
		"--gateway.jwt.public-keys[0].public-key=$JWT_PUBLIC_KEY" \
		"--gateway.internal-token.secret=$INTERNAL_TOKEN_SECRET" \
		"--gateway.rate-limit.client-ip=x-forwarded-for-1"
fi

wants auth && wait_health auth "http://127.0.0.1:8081/actuator/health"
wants member && wait_health member "http://127.0.0.1:8082/actuator/health"
wants program && wait_health program "http://127.0.0.1:8084/actuator/health"
wants booking && wait_health booking "http://127.0.0.1:8083/actuator/health"
wants gateway && wait_health gateway "http://127.0.0.1:8000/actuator/health"

# 게이트웨이가 Eureka에서 서비스를 찾을 때까지 기다린다
if wants gateway; then
	for _ in $(seq 1 30); do
		apps=$(curl -s -H 'Accept: application/json' http://localhost:8761/eureka/apps | grep -o '"app":"[A-Z-]*"' | sort -u | tr '\n' ' ' || true)
		[[ "$apps" == *AUTH-SERVICE* && "$apps" == *PROGRAM-TEMPLE-SERVICE* && "$apps" == *BOOKING-PAYMENT-SERVICE* ]] && break
		sleep 2
	done
	echo "Eureka 등록: $apps"
	sleep 6   # 게이트웨이 레지스트리 갱신(5초) 대기
fi
echo "기동 완료. 로그: $LOG_DIR"
