#!/usr/bin/env bash
# 밤 측정 한 번에 돌리기: 기동 확인 → 초기화 → 데우기 → 계단 측정(무너질 때까지) → 2만 명 전체 흐름 → (선택) #165 측정 → 정리.
# 측정 중 2초마다 서비스 지표·노트북 자원을 모으고, 노트북이 한계면 그 단계에서 멈춘다("노트북 한계로 중단").
# 비밀값은 $LOCAL_STACK/env/secrets.env에서만 읽고 결과 파일에 쓰지 않는다.
#
#   perf/full-stack/run-night.sh
#   STAGE_VUS="10 50 100" STAGE_DURATION=1m SKIP_SHARED=true perf/full-stack/run-night.sh   # 짧게
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
LOCAL_STACK="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
export LOCAL_STACK
OUT_DIR="${OUT_DIR:-$LOCAL_STACK/results/night-$(date +%Y%m%d-%H%M%S)}"
# 승인까지 잴지. true면 가짜 토스 + 토스 주소 패치 jar로 띄운다
APPROVE="${APPROVE:-true}"
PATCHED_JAR="${PATCHED_JAR:-$LOCAL_STACK/booking-payment-patched/build/libs/nirvana-booking-payment-service-0.0.1-SNAPSHOT.jar}"
STAGE_VUS="${STAGE_VUS:-10 50 100 200 500 1000 1500 2000 3000 4000 5000}"
STAGE_DURATION="${STAGE_DURATION:-2m}"
STAGE_RAMP="${STAGE_RAMP:-30s}"
MAX_ERROR_RATE="${MAX_ERROR_RATE:-0.05}"
PREPARE_MAX_ERROR_RATE="${PREPARE_MAX_ERROR_RATE:-0.2}"
# p95가 앞 단계의 이 배수 이상이면 무너짐. 작은 값끼리의 흔들림은 무시한다(P95_FLOOR_MS 미만)
P95_JUMP="${P95_JUMP:-3}"
P95_FLOOR_MS="${P95_FLOOR_MS:-100}"
SHARED_USERS="${SHARED_USERS:-20000}"
MAX_SHARED_VUS="${MAX_SHARED_VUS:-2000}"
SHARED_MAX_DURATION="${SHARED_MAX_DURATION:-90m}"
SKIP_SHARED="${SKIP_SHARED:-false}"
RUN_165="${RUN_165:-true}"
SCRIPT_165="${SCRIPT_165:-$HOME/nirvana/worktrees/nirvana-booking-payment-service-k6pay/perf/k6/run-booking-to-prepare.sh}"
# 노트북 보호: 여유 메모리 1GB 미만 또는 k6 메모리 4GB 초과가 30초 이어지면 멈춘다
GUARD_MIN_FREE_MB="${GUARD_MIN_FREE_MB:-1024}"
GUARD_MAX_K6_MB="${GUARD_MAX_K6_MB:-4096}"
GUARD_SECONDS="${GUARD_SECONDS:-30}"
DRAIN_TIMEOUT="${DRAIN_TIMEOUT:-300}"

mkdir -p "$OUT_DIR"
REPORT="$OUT_DIR/report.md"
GUARD_FLAG="$OUT_DIR/.guard-tripped"
K6_PID_FILE="$OUT_DIR/.k6.pid"
set -a
# shellcheck disable=SC1091
source "$LOCAL_STACK/env/secrets.env"
set +a

log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT_DIR/run.log"; }
mysql_q() { docker exec -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysql -uroot -N -e "$1" 2> /dev/null; }
metric() {
	curl -s -m 1 "$1/actuator/metrics/$2${3:+?tag=$3}" | grep -o '"value":[0-9.eE+-]*' | head -1 | cut -d: -f2
}

# ── 지표 수집 ─────────────────────────────────────────────
# 2초마다: 노트북 CPU·여유 메모리·k6 메모리, 서비스별 hikari·tomcat·heap·CPU, 게이트웨이 요청 누적, Redis·MySQL 상태
sample_metrics() {
	local file="$OUT_DIR/metrics.csv"
	local services="auth:8081 member:8082 program:8084 booking:8083"
	local header="epoch,stage,laptopCpuPct,freeMemMb,k6RssMb"
	for s in $services; do
		n=${s%%:*}
		header+=",${n}HikariActive,${n}HikariPending,${n}TomcatBusy,${n}HeapMb,${n}Cpu"
	done
	header+=",gwHeapMb,gwCpu,gwReqCount,gwReqTotalSec,redisClients,redisOps,mysqlThreadsConnected,mysqlThreadsRunning,mysqlRowLockWaits"
	echo "$header" > "$file"
	local page_size bad_since=0
	page_size=$(sysctl -n hw.pagesize)
	while true; do
		local cpu free_mb k6_mb row
		cpu=$(ps -A -o %cpu= | awk -v n="$(sysctl -n hw.ncpu)" '{s+=$1} END {printf "%.1f", s / n}')
		free_mb=$(vm_stat | awk -v ps="$page_size" '/Pages free|Pages inactive|Pages speculative|Pages purgeable/ {gsub("\\.","",$NF); s+=$NF} END {printf "%d", s*ps/1048576}')
		k6_mb=$(ps -axo rss=,comm= | awk '$2 ~ /k6$/ {s+=$1} END {printf "%d", s/1024}')
		row="$(date +%s),$(cat "$OUT_DIR/.stage" 2> /dev/null),$cpu,$free_mb,$k6_mb"
		for s in $services; do
			url="http://127.0.0.1:${s##*:}"
			heap=$(metric "$url" jvm.memory.used area:heap)
			row+=",$(metric "$url" hikaricp.connections.active),$(metric "$url" hikaricp.connections.pending)"
			row+=",$(metric "$url" tomcat.threads.busy),$(awk -v h="${heap:-0}" 'BEGIN {printf "%d", h / 1048576}'),$(metric "$url" process.cpu.usage)"
		done
		gw="http://127.0.0.1:8000"
		gw_heap=$(metric "$gw" jvm.memory.used area:heap)
		gw_req=$(curl -s -m 1 "$gw/actuator/metrics/http.server.requests" | python3 -c "
import json,sys; d={m['statistic']: m['value'] for m in json.load(sys.stdin)['measurements']}; print(f\"{int(d.get('COUNT',0))},{d.get('TOTAL_TIME',0):.3f}\")" 2> /dev/null || echo ',')
		redis=$(docker exec loadtest-redis redis-cli INFO 2> /dev/null | tr -d '\r' | awk -F: '/^connected_clients|^instantaneous_ops_per_sec/ {printf "%s,", $2}')
		mysql=$(mysql_q "SELECT VARIABLE_VALUE FROM performance_schema.global_status WHERE VARIABLE_NAME IN
			('Threads_connected','Threads_running','Innodb_row_lock_current_waits') ORDER BY FIELD(VARIABLE_NAME,
			'Threads_connected','Threads_running','Innodb_row_lock_current_waits')" | tr '\n' ',' | sed 's/,$//')
		row+=",$(awk -v h="${gw_heap:-0}" 'BEGIN {printf "%d", h / 1048576}'),$(metric "$gw" process.cpu.usage),$gw_req,${redis%,},$mysql"
		echo "$row" >> "$file"
		sleep 1
		# 노트북 보호 장치
		if ((free_mb < GUARD_MIN_FREE_MB || k6_mb > GUARD_MAX_K6_MB)); then
			((bad_since == 0)) && bad_since=$(date +%s)
		else
			bad_since=0
		fi
		if ((bad_since > 0 && $(date +%s) - bad_since >= GUARD_SECONDS)) && [[ ! -f "$GUARD_FLAG" ]]; then
			echo "free=${free_mb}MB k6=${k6_mb}MB" > "$GUARD_FLAG"
			[[ -f "$K6_PID_FILE" ]] && kill -INT "$(cat "$K6_PID_FILE")" 2> /dev/null
		fi
	done
}

# 10초마다 컨테이너·자바 프로세스 자원
sample_docker() {
	echo "epoch,name,cpuPct,mem" > "$OUT_DIR/docker-stats.csv"
	while true; do
		docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}}' loadtest-mysql loadtest-redis loadtest-kafka 2> /dev/null \
			| sed "s/^/$(date +%s),/" >> "$OUT_DIR/docker-stats.csv"
		ps -axo pid=,%cpu=,rss=,command= | awk -v now="$(date +%s)" '/-jar .*(eureka|gateway|auth|member|app\.jar|booking)/ && !/awk/ {
			n=$NF; for (i=4;i<=NF;i++) if ($i ~ /\.jar$/) n=$i; sub(".*/","",n); printf "%s,java:%s,%s%%,%dMiB\n", now, n, $2, $3/1024}' \
			>> "$OUT_DIR/docker-stats.csv" 2> /dev/null
		sleep 10
	done
}

# ── 데이터 ───────────────────────────────────────────────
# 예약·결제 아웃박스가 다 나갈 때까지 기다린다(다음 단계 시작 전, 확인 SQL 전)
wait_drain() {
	local deadline=$((SECONDS + DRAIN_TIMEOUT)) left
	while ((SECONDS < deadline)); do
		left=$(mysql_q "SELECT (SELECT COUNT(*) FROM nirvana_booking.outboxEvents WHERE status = 'PENDING')
			+ (SELECT COUNT(*) FROM nirvana_payment.outboxEvents WHERE status = 'PENDING')")
		[[ "$left" == "0" ]] && return 0
		sleep 3
	done
	log "경고: ${DRAIN_TIMEOUT}초 안에 아웃박스가 비지 않았습니다 (남은 $left)"
}

# 확정 예약 수 = 승인 성공 결제 수 = 가짜 토스 승인 수 인지 확인한다
check_counts() {
	local label=$1 counts toss
	counts=$(mysql_q "SELECT
		(SELECT COUNT(*) FROM nirvana_booking.bookings),
		(SELECT COUNT(*) FROM nirvana_booking.bookings WHERE status = 'CONFIRMED'),
		(SELECT COUNT(*) FROM nirvana_payment.paymentTransactions WHERE transactionType = 'PAYMENT' AND status = 'SUCCEEDED'),
		(SELECT COUNT(*) FROM nirvana_payment.paymentTransactions WHERE transactionType = 'PAYMENT' AND status IN ('UNKNOWN', 'APPROVING')),
		(SELECT COUNT(*) FROM nirvana_payment.paymentTargets),
		(SELECT COUNT(*) FROM nirvana_booking.bookings b JOIN nirvana_booking.scheduleInventory s ON s.scheduleUuid = b.scheduleUuid
		  WHERE s.reservedCount > s.capacity)" | tr '\t' ' ')
	toss=$(curl -s -m 2 http://127.0.0.1:18090/__stats | python3 -c "import json,sys; print(json.load(sys.stdin).get('POST /v1/payments/confirm',0))" 2> /dev/null || echo '-')
	read -r total confirmed succeeded unknown targets oversold <<< "$counts"
	local verdict="일치"
	[[ "$APPROVE" == "true" && "$confirmed" != "$succeeded" ]] && verdict="불일치(확정≠승인성공)"
	echo "| $label | $total | $confirmed | $succeeded | $unknown | $targets | $toss | $oversold | $verdict |" >> "$OUT_DIR/counts.md"
	log "확인 $label: 예약 $total, 확정 $confirmed, 승인성공 $succeeded, 승인불명 $unknown, 결제대상 $targets, 가짜토스 승인 누적 $toss → $verdict"
}

# ── k6 실행 ──────────────────────────────────────────────
run_k6() {
	local name=$1
	shift
	echo "$name" > "$OUT_DIR/.stage"
	env "$@" APPROVE="$APPROVE" TEST_USER_PASSWORD="$TEST_USER_PASSWORD" USERS="$SHARED_USERS" \
		MAX_ERROR_RATE="$MAX_ERROR_RATE" PREPARE_MAX_ERROR_RATE="$PREPARE_MAX_ERROR_RATE" STAGE_TAG="$name" \
		k6 run --summary-export "$OUT_DIR/$name-summary.json" "$ROOT/perf/k6/full-flow.js" \
		> "$OUT_DIR/$name-k6.txt" 2>&1 &
	local pid=$!
	echo "$pid" > "$K6_PID_FILE"
	wait "$pid"
	local code=$?
	rm -f "$K6_PID_FILE"
	echo "" > "$OUT_DIR/.stage"
	return $code
}

# 단계 요약 JSON → 표 한 줄 + 무너짐 판정. 앞 단계 요약 파일을 두 번째 인자로 받는다
evaluate() {
	python3 - "$1" "${2:-}" "$MAX_ERROR_RATE" "$PREPARE_MAX_ERROR_RATE" "$P95_JUMP" "$P95_FLOOR_MS" << 'PY'
import json, sys
cur_file, prev_file, max_err, prep_err, jump, floor = sys.argv[1], sys.argv[2], *map(float, sys.argv[3:])
steps = ['login', 'home', 'detail', 'booking_page', 'booking', 'target_wait', 'prepare', 'approve', 'confirm_wait']
def load(path):
    try:
        return json.load(open(path))['metrics']
    except Exception:
        return None
cur, prev = load(cur_file), load(prev_file) if prev_file else None
if cur is None:
    print('|요약 없음|||||'); print('COLLAPSE 요약 파일 없음'); sys.exit()
reasons, cells = [], []
for step in steps:
    trend, rate = cur.get(f'step_{step}'), cur.get(f'step_failed{{step:{step}}}')
    if not trend:
        continue
    err = rate['value'] if rate else 0
    p95 = trend.get('p(95)', 0)
    cells.append(f"{step} p95 {p95:.0f}ms / 실패 {err:.2%}")
    limit = prep_err if step == 'prepare' else max_err
    if err > limit:
        reasons.append(f'{step} 실패율 {err:.2%} > {limit:.0%}')
    if prev and prev.get(f'step_{step}'):
        before = prev[f'step_{step}'].get('p(95)', 0)
        if p95 >= floor and before > 0 and p95 >= before * jump:
            reasons.append(f'{step} p95 {before:.0f}→{p95:.0f}ms ({p95 / before:.1f}배)')
flows = cur.get('flow_completed', {}).get('count', 0)
dur = cur.get('flow_duration', {}).get('p(95)', 0)
prep5 = cur.get('prepare_5xx', {}).get('count', 0)
appr5 = cur.get('approve_5xx', {}).get('count', 0)
rate = cur.get('iterations', {}).get('rate', 0)
print(f"| 흐름 완료 {flows} ({rate:.1f}/s), 흐름 p95 {dur / 1000:.1f}s, 결제준비 5xx {prep5}, 승인 5xx {appr5} | " + ' · '.join(cells) + ' |')
print('COLLAPSE ' + '; '.join(reasons) if reasons else 'OK')
PY
}

cleanup() {
	[[ -n "${SAMPLER_PID:-}" ]] && kill "$SAMPLER_PID" 2> /dev/null
	[[ -n "${DOCKER_SAMPLER_PID:-}" ]] && kill "$DOCKER_SAMPLER_PID" 2> /dev/null
	pkill -P $$ 2> /dev/null || true
}
trap cleanup EXIT

# ── 1. 기동 확인 ─────────────────────────────────────────
log "결과 폴더: $OUT_DIR"
{
	echo "# 전체 흐름 밤 측정 $(date '+%Y-%m-%d %H:%M')"
	echo
	echo "- 승인 포함: $APPROVE (가짜 토스), 단계 유지 $STAGE_DURATION, 올리는 시간 $STAGE_RAMP"
	echo "- 무너짐 기준: 단계 실패율 > $MAX_ERROR_RATE (결제 준비 > $PREPARE_MAX_ERROR_RATE) 또는 p95가 앞 단계의 ${P95_JUMP}배 이상(${P95_FLOOR_MS}ms 이상일 때)"
	echo "- 노트북 보호: 여유 메모리 < ${GUARD_MIN_FREE_MB}MB 또는 k6 메모리 > ${GUARD_MAX_K6_MB}MB 가 ${GUARD_SECONDS}초"
	echo
} > "$REPORT"
echo "| 시점 | 예약 | 확정 | 승인성공 | 승인불명 | 결제대상 | 가짜토스 승인 누적 | 초과예약 | 판정 |" > "$OUT_DIR/counts.md"
echo "|---|---|---|---|---|---|---|---|---|" >> "$OUT_DIR/counts.md"

log "[1] 서비스 재기동 (승인 포함=$APPROVE)"
"$SCRIPT_DIR/stop.sh" > /dev/null
if [[ "$APPROVE" == "true" ]]; then
	FAKE_TOSS=true BOOKING_JAR="$PATCHED_JAR" "$SCRIPT_DIR/start.sh" >> "$OUT_DIR/run.log" 2>&1 || { log "기동 실패 (run.log)"; exit 1; }
else
	"$SCRIPT_DIR/start.sh" >> "$OUT_DIR/run.log" 2>&1 || { log "기동 실패 (run.log)"; exit 1; }
fi
for svc in 8081 8082 8083 8084 8000; do
	curl -sf "http://127.0.0.1:$svc/actuator/health" | grep -q '"UP"' || { log "포트 $svc 헬스 실패"; exit 1; }
done

# 조회 전용 큰 카탈로그는 예약 사본이 없어 예약이 실패한다. 홈 목록 앞쪽을 차지하므로 남아 있으면 멈춘다
large=$(mysql_q "SELECT COUNT(*) FROM nirvana_program.programs WHERE uuid LIKE '1c000000-%'")
if [[ "${large:-0}" -gt 0 ]]; then
	log "중단: 조회 전용 큰 카탈로그(프로그램 ${large}개)가 있습니다. SEED_SCALE=large DROP_LARGE=true $SCRIPT_DIR/seed.sh 로 지운 뒤 다시 실행하세요."
	exit 1
fi

users=$(mysql_q "SELECT COUNT(*) FROM nirvana_auth.userAccounts WHERE email LIKE 'loadtest-%@loadtest.local'")
if [[ "$users" -lt "$SHARED_USERS" ]]; then
	log "시험 계정 ${users}명 < ${SHARED_USERS}명 → 시드"
	USERS="$SHARED_USERS" "$SCRIPT_DIR/seed.sh" >> "$OUT_DIR/run.log" 2>&1 || { log "시드 실패"; exit 1; }
fi

# ── 2. 초기화·데우기 ─────────────────────────────────────
log "[2] 초기화 + 데우기 (VU 5, 40초)"
"$SCRIPT_DIR/reset.sh" >> "$OUT_DIR/run.log"
run_k6 warmup MODE=constant VUS=5 RAMP=5s DURATION=40s ABORT_ON_FAIL=false || true
if [[ "$APPROVE" == "true" ]]; then
	toss_confirms=$(curl -s http://127.0.0.1:18090/__stats | python3 -c "import json,sys; print(json.load(sys.stdin).get('POST /v1/payments/confirm',0))" 2> /dev/null || echo 0)
	confirmed=$(mysql_q "SELECT COUNT(*) FROM nirvana_booking.bookings WHERE status = 'CONFIRMED'")
	if [[ "$toss_confirms" -lt 1 || "$confirmed" -lt 1 ]]; then
		log "중단: 데우기에서 가짜 토스 승인($toss_confirms)이나 확정 예약($confirmed)이 없습니다. 토스 주소 설정을 확인하세요."
		exit 1
	fi
	log "가짜 토스 승인 ${toss_confirms}건, 확정 ${confirmed}건 확인 (진짜 토스 주소로는 나가지 않음)"
fi
wait_drain
check_counts warmup
"$SCRIPT_DIR/reset.sh" >> "$OUT_DIR/run.log"

sample_metrics &
SAMPLER_PID=$!
sample_docker &
DOCKER_SAMPLER_PID=$!

# ── 3. 계단 측정 ─────────────────────────────────────────
log "[3] 계단 측정: $STAGE_VUS"
{
	echo "## 1. 계단 측정"
	echo
	echo "| VU | 결과 | 요약 | 단계별 |"
	echo "|---|---|---|---|"
} >> "$REPORT"
prev_summary=""
stable_vus=0
stop_reason="모든 단계 통과"
for vus in $STAGE_VUS; do
	log "  단계 VU $vus 시작"
	run_k6 "stage-$vus" MODE=constant VUS="$vus" RAMP="$STAGE_RAMP" DURATION="$STAGE_DURATION"
	code=$?
	result=$(evaluate "$OUT_DIR/stage-$vus-summary.json" "$prev_summary")
	row=$(echo "$result" | head -1)
	verdict=$(echo "$result" | tail -1)
	if [[ -f "$GUARD_FLAG" ]]; then
		echo "| $vus | 노트북 한계로 중단 ($(cat "$GUARD_FLAG")) $row" >> "$REPORT"
		stop_reason="VU ${vus}에서 노트북 한계로 중단 ($(cat "$GUARD_FLAG")). 서비스 한계가 아님"
		log "  $stop_reason"
		break
	fi
	if [[ "$verdict" != "OK" || $code -eq 99 ]]; then
		[[ $code -eq 99 && "$verdict" == "OK" ]] && verdict="COLLAPSE k6 임계값 초과로 단계 중 중단"
		echo "| $vus | 무너짐: ${verdict#COLLAPSE } $row" >> "$REPORT"
		stop_reason="VU ${vus}에서 무너짐: ${verdict#COLLAPSE }"
		log "  $stop_reason"
		wait_drain
		check_counts "stage-$vus"
		break
	fi
	echo "| $vus | 통과 $row" >> "$REPORT"
	stable_vus=$vus
	prev_summary="$OUT_DIR/stage-$vus-summary.json"
	wait_drain
	check_counts "stage-$vus"
	"$SCRIPT_DIR/reset.sh" >> "$OUT_DIR/run.log"
done
{
	echo
	echo "- 멈춘 이유: $stop_reason"
	echo "- 안정 VU(마지막 통과 단계): $stable_vus"
	echo
} >> "$REPORT"
log "  안정 VU: $stable_vus ($stop_reason)"

# ── 4. 2만 명 전체 흐름 (shared-iterations) ─────────────
if [[ "$SKIP_SHARED" != "true" && $stable_vus -gt 0 && ! -f "$GUARD_FLAG" ]]; then
	shared_vus=$((stable_vus < MAX_SHARED_VUS ? stable_vus : MAX_SHARED_VUS))
	log "[4] ${SHARED_USERS}명 전체 흐름: VU ${shared_vus}가 나눠 한 명씩 1회"
	"$SCRIPT_DIR/reset.sh" >> "$OUT_DIR/run.log"
	started=$(date +%s)
	run_k6 shared MODE=shared VUS="$shared_vus" TOTAL_USERS="$SHARED_USERS" MAX_DURATION="$SHARED_MAX_DURATION" ABORT_ON_FAIL=false
	elapsed=$(($(date +%s) - started))
	result=$(evaluate "$OUT_DIR/shared-summary.json" "")
	guard=""
	[[ -f "$GUARD_FLAG" ]] && guard=" (노트북 한계로 중단: $(cat "$GUARD_FLAG"))"
	{
		echo "## 2. ${SHARED_USERS}명 전체 흐름"
		echo
		echo "- VU $shared_vus, 총 소요 ${elapsed}초 ($((elapsed / 60))분)$guard"
		echo "- $(echo "$result" | head -1 | sed 's/^| //; s/ |$//')"
		echo "- 판정: $(echo "$result" | tail -1)"
		echo
	} >> "$REPORT"
	wait_drain
	check_counts shared
	log "  완료: ${elapsed}초"
else
	log "[4] 2만 명 전체 흐름 건너뜀 (SKIP_SHARED=$SKIP_SHARED, 안정 VU $stable_vus)"
fi

kill "$SAMPLER_PID" "$DOCKER_SAMPLER_PID" 2> /dev/null
SAMPLER_PID=""
DOCKER_SAMPLER_PID=""

# ── 5. (선택) #165 예약 → 결제 준비 측정 ─────────────────
if [[ "$RUN_165" == "true" && -x "$SCRIPT_165" ]]; then
	log "[5] #165 run-booking-to-prepare.sh (앱 직접, loadtest-mysql)"
	"$SCRIPT_DIR/reset.sh" >> "$OUT_DIR/run.log"
	# 사용자 booking-mysql을 건드리지 않게 loadtest-mysql과 root 계정을 넘긴다
	INTERNAL_TOKEN="$INTERNAL_TOKEN_SECRET" DB_USERNAME=root DB_PASSWORD="$MYSQL_ROOT_PASSWORD" \
		MYSQL_CONTAINER=loadtest-mysql BASE_URL=http://localhost:8083 OUT_DIR="$OUT_DIR/run-165" \
		"$SCRIPT_165" > "$OUT_DIR/run-165.txt" 2>&1
	echo "## 3. #165 예약→결제 준비: 종료 코드 $? (자세히: run-165.txt, run-165/)" >> "$REPORT"
elif [[ "$RUN_165" == "true" ]]; then
	log "[5] #165 스크립트가 없어 건너뜀: $SCRIPT_165"
	echo "## 3. #165 예약→결제 준비: 스크립트 없음, 건너뜀" >> "$REPORT"
fi

# ── 6. 정리 ──────────────────────────────────────────────
{
	echo
	echo "## 수 확인 (확정 = 승인 성공)"
	echo
	cat "$OUT_DIR/counts.md"
	echo
	echo "파일: stage-*-summary.json(k6 요약), stage-*-k6.txt(k6 출력), metrics.csv(2초 지표), docker-stats.csv(10초 자원), run.log"
} >> "$REPORT"
"$SCRIPT_DIR/reset.sh" >> "$OUT_DIR/run.log"
"$SCRIPT_DIR/stop.sh" >> "$OUT_DIR/run.log"
log "끝. 보고서: $REPORT"
