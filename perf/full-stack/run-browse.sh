#!/usr/bin/env bash
# 조회 전용 측정 한 번에: 재기동(느린 쿼리 로그 켬) → 큰 카탈로그 확인 → EXPLAIN 저장 → 데우기 → 초당 요청 수 계단(무너질 때까지) → 느린 쿼리 요약.
# 계단마다 k6 한 번(perf/k6/browse-only.js). 무너짐 기준·노트북 보호는 run-night.sh와 같다.
# 비밀값은 $LOCAL_STACK/env/secrets.env에서만 읽고 결과 파일에 쓰지 않는다.
#
#   perf/full-stack/run-browse.sh
#   STAGE_RATES="10" STAGE_DURATION=30s STAGE_RAMP=5s WARMUP_DURATION=10s perf/full-stack/run-browse.sh   # 짧게 확인
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
LOCAL_STACK="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
export LOCAL_STACK
OUT_DIR="${OUT_DIR:-$LOCAL_STACK/results/browse-$(date +%Y%m%d-%H%M%S)}"
STAGE_RATES="${STAGE_RATES:-50 100 200 400 800 1600}"
STAGE_DURATION="${STAGE_DURATION:-2m}"
STAGE_RAMP="${STAGE_RAMP:-20s}"
WARMUP_RATE="${WARMUP_RATE:-20}"
WARMUP_DURATION="${WARMUP_DURATION:-40s}"
MAX_ERROR_RATE="${MAX_ERROR_RATE:-0.05}"
# p95가 앞 단계의 이 배수 이상이면 무너짐. 작은 값끼리의 흔들림은 무시한다(P95_FLOOR_MS 미만)
P95_JUMP="${P95_JUMP:-3}"
P95_FLOOR_MS="${P95_FLOOR_MS:-100}"
# 목표만큼 요청을 못 보낸 비율(VU가 모자라 버린 반복)이 이보다 크면 무너짐
MAX_DROP_RATE="${MAX_DROP_RATE:-0.05}"
SLOW_QUERY_SEC="${SLOW_QUERY_SEC:-0.1}"
# 큰 카탈로그가 없으면 넣는다. false면 지금 있는 데이터로 잰다
SEED_LARGE="${SEED_LARGE:-true}"
STOP_AFTER="${STOP_AFTER:-true}"
GUARD_MIN_FREE_MB="${GUARD_MIN_FREE_MB:-1024}"
GUARD_MAX_K6_MB="${GUARD_MAX_K6_MB:-4096}"
GUARD_SECONDS="${GUARD_SECONDS:-30}"

mkdir -p "$OUT_DIR"
REPORT="$OUT_DIR/report.md"
GUARD_FLAG="$OUT_DIR/.guard-tripped"
K6_PID_FILE="$OUT_DIR/.k6.pid"
set -a
# shellcheck disable=SC1091
source "$LOCAL_STACK/env/secrets.env"
set +a

log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT_DIR/run.log"; }
mysql_q() { docker exec -i -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysql -uroot --default-character-set=utf8mb4 -N "$@" 2>> "$OUT_DIR/mysql-errors.log"; }
# 표 머리글이 있는 출력(EXPLAIN)
mysql_t() { docker exec -i -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" loadtest-mysql mysql -uroot --default-character-set=utf8mb4 -t "$@" 2>> "$OUT_DIR/mysql-errors.log"; }
metric() {
	curl -s -m 1 "$1/actuator/metrics/$2${3:+?tag=$3}" | grep -o '"value":[0-9.eE+-]*' | head -1 | cut -d: -f2
}
usage_count() { curl -s "http://127.0.0.1:8084/actuator/metrics/hikaricp.connections.usage?tag=pool:$1" | grep -o '"COUNT","value":[0-9.]*' | cut -d: -f2; }

# ── 지표 수집 ─────────────────────────────────────────────
# 2초마다: 노트북 CPU·여유 메모리·k6 메모리, 프로그램 서비스 풀 3개·tomcat·heap·CPU, 예약(남은 자리)·게이트웨이 CPU, MySQL 상태
sample_metrics() {
	local file="$OUT_DIR/metrics.csv" p="http://127.0.0.1:8084" b="http://127.0.0.1:8083" gw="http://127.0.0.1:8000"
	echo "epoch,stage,laptopCpuPct,freeMemMb,k6RssMb,pool1Active,pool1Pending,pool2Active,pool2Pending,pool3Active,pool3Pending,programTomcatBusy,programHeapMb,programCpu,bookingTomcatBusy,bookingHikariActive,bookingCpu,gwHeapMb,gwCpu,mysqlThreadsConnected,mysqlThreadsRunning,mysqlQuestions,mysqlSlowQueries" > "$file"
	local page_size bad_since=0
	page_size=$(sysctl -n hw.pagesize)
	while true; do
		local cpu free_mb k6_mb row heap gw_heap
		cpu=$(ps -A -o %cpu= | awk -v n="$(sysctl -n hw.ncpu)" '{s+=$1} END {printf "%.1f", s / n}')
		free_mb=$(vm_stat | awk -v ps="$page_size" '/Pages free|Pages inactive|Pages speculative|Pages purgeable/ {gsub("\\.","",$NF); s+=$NF} END {printf "%d", s*ps/1048576}')
		k6_mb=$(ps -axo rss=,comm= | awk '$2 ~ /k6$/ {s+=$1} END {printf "%d", s/1024}')
		row="$(date +%s),$(cat "$OUT_DIR/.stage" 2> /dev/null),$cpu,$free_mb,$k6_mb"
		for n in 1 2 3; do
			row+=",$(metric "$p" hikaricp.connections.active "pool:HikariPool-$n"),$(metric "$p" hikaricp.connections.pending "pool:HikariPool-$n")"
		done
		heap=$(metric "$p" jvm.memory.used area:heap)
		row+=",$(metric "$p" tomcat.threads.busy),$(awk -v h="${heap:-0}" 'BEGIN {printf "%d", h / 1048576}'),$(metric "$p" process.cpu.usage)"
		row+=",$(metric "$b" tomcat.threads.busy),$(metric "$b" hikaricp.connections.active),$(metric "$b" process.cpu.usage)"
		gw_heap=$(metric "$gw" jvm.memory.used area:heap)
		row+=",$(awk -v h="${gw_heap:-0}" 'BEGIN {printf "%d", h / 1048576}'),$(metric "$gw" process.cpu.usage)"
		row+=",$(mysql_q -e "SELECT VARIABLE_VALUE FROM performance_schema.global_status WHERE VARIABLE_NAME IN
			('Threads_connected','Threads_running','Questions','Slow_queries') ORDER BY FIELD(VARIABLE_NAME,
			'Threads_connected','Threads_running','Questions','Slow_queries')" | tr '\n' ',' | sed 's/,$//')"
		echo "$row" >> "$file"
		sleep 1
		# 노트북 보호 장치 (run-night.sh와 같음)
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

sample_docker() {
	echo "epoch,name,cpuPct,mem" > "$OUT_DIR/docker-stats.csv"
	while true; do
		docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}}' loadtest-mysql loadtest-redis 2> /dev/null \
			| sed "s/^/$(date +%s),/" >> "$OUT_DIR/docker-stats.csv"
		ps -axo pid=,%cpu=,rss=,command= | awk -v now="$(date +%s)" '/-jar .*(gateway|app\.jar|booking)/ && !/awk/ {
			n=$NF; for (i=4;i<=NF;i++) if ($i ~ /\.jar$/) n=$i; sub(".*/","",n); printf "%s,java:%s,%s%%,%dMiB\n", now, n, $2, $3/1024}' \
			>> "$OUT_DIR/docker-stats.csv" 2> /dev/null
		sleep 10
	done
}

# ── EXPLAIN ──────────────────────────────────────────────
# 프로그램 서비스 코드(ProgramSpecifications, TempleRepository, ProgramScheduleRepository)와 같은 모양의 SQL을 EXPLAIN·EXPLAIN ANALYZE 한다.
# 판매 중 사찰 UUID 목록은 앱처럼 실제 값을 IN에 넣는다(파일에는 개수만 적는다)
# 긴 UUID 목록은 개수 없이 <UUID 목록>으로 줄여 적는다
short_lists() { perl -pe "s/\((?:'[^']*',\s*)+'[^']*'\)/(<UUID 목록>)/g"; }

explain_one() {
	local title=$1 sql=$2 shown
	shown=$(echo "$sql" | short_lists)
	{
		echo "### $title"
		echo
		echo '```sql'
		echo "$shown"
		echo '```'
		echo
		echo '```'
		mysql_t -e "EXPLAIN $sql" | short_lists
		echo
		mysql_q -e "EXPLAIN ANALYZE $sql" | sed 's/\\n/\n/g' | short_lists
		echo '```'
		echo
	} >> "$OUT_DIR/explain.md"
}

write_explain() {
	local selling region_temples keyword_temples program_id day
	selling=$(mysql_q -e "SET SESSION group_concat_max_len = 4194304;
		SELECT GROUP_CONCAT(QUOTE(uuid)) FROM nirvana_temple.temples WHERE status = 'ACTIVE' AND deletedAt IS NULL")
	region_temples=$(mysql_q -e "SET SESSION group_concat_max_len = 4194304;
		SELECT GROUP_CONCAT(QUOTE(uuid)) FROM nirvana_temple.temples WHERE region = '47' AND deletedAt IS NULL")
	keyword_temples=$(mysql_q -e "SET SESSION group_concat_max_len = 4194304;
		SELECT GROUP_CONCAT(QUOTE(uuid)) FROM nirvana_temple.temples WHERE name LIKE '%정혜%' AND deletedAt IS NULL")
	program_id=$(mysql_q -e "SELECT id FROM nirvana_program.programs WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 1")
	day=$(date -v+14d +%Y-%m-%d)
	local on_sale="p.deletedAt IS NULL AND p.status = 'ACTIVE' AND p.adminSuspended = 0 AND p.templeUuid IN ($selling)"
	{
		echo "# EXPLAIN $(date '+%Y-%m-%d %H:%M')"
		echo
		echo "데이터: $(mysql_q -e "SELECT CONCAT('사찰 ', (SELECT COUNT(*) FROM nirvana_temple.temples), '(판매 중 ',
			(SELECT COUNT(*) FROM nirvana_temple.temples WHERE status = 'ACTIVE'), '), 프로그램 ', (SELECT COUNT(*) FROM nirvana_program.programs),
			', 회차 ', (SELECT COUNT(*) FROM nirvana_program.programSchedules))")"
		echo
	} > "$OUT_DIR/explain.md"
	explain_one "1. 판매 중 사찰 UUID (모든 프로그램 목록 요청마다)" \
		"SELECT t.uuid FROM nirvana_temple.temples t WHERE t.status = 'ACTIVE' AND t.deletedAt IS NULL"
	explain_one "2. 홈 프로그램 목록 (size=100, 최근 등록 순)" \
		"SELECT p.* FROM nirvana_program.programs p WHERE $on_sale ORDER BY p.id DESC LIMIT 100"
	explain_one "3. 홈 프로그램 목록 전체 수 (페이지 count)" \
		"SELECT COUNT(p.id) FROM nirvana_program.programs p WHERE $on_sale"
	explain_one "4. 검색어 (프로그램명 LIKE 또는 사찰명이 맞는 사찰)" \
		"SELECT p.* FROM nirvana_program.programs p WHERE $on_sale AND (p.name LIKE '%정혜%' ESCAPE '!' OR p.templeUuid IN (${keyword_temples:-''})) ORDER BY p.id DESC LIMIT 100"
	explain_one "5. 지역 필터 (경북 사찰 UUID를 IN에 한 번 더)" \
		"SELECT p.* FROM nirvana_program.programs p WHERE $on_sale AND p.templeUuid IN (${region_temples:-''}) AND p.category = 'TEMPLE_STAY' ORDER BY p.id DESC LIMIT 100"
	explain_one "6. 날짜 필터 (그날 입실하는 판매 중 회차가 있는 프로그램)" \
		"SELECT p.* FROM nirvana_program.programs p WHERE $on_sale AND EXISTS (SELECT s.id FROM nirvana_program.programSchedules s WHERE s.deletedAt IS NULL AND s.programId = p.id AND s.status = 'ACTIVE' AND s.operationStartDate = '$day') ORDER BY p.id DESC LIMIT 100"
	explain_one "7. 사찰 목록 (공개 상태, 이름순 size=100)" \
		"SELECT t.* FROM nirvana_temple.temples t WHERE t.deletedAt IS NULL AND t.status IN ('ACTIVE', 'INACTIVE') ORDER BY t.name, t.id LIMIT 100"
	explain_one "8. 사찰 검색 (지역 + 사찰명 LIKE)" \
		"SELECT t.* FROM nirvana_temple.temples t WHERE t.deletedAt IS NULL AND t.region = '47' AND t.name LIKE '%정혜%' ESCAPE '!' AND t.status IN ('ACTIVE', 'INACTIVE') ORDER BY t.name, t.id LIMIT 100"
	explain_one "9. 회차 목록 (판매 중, 오늘부터, 입실일 순 size=100)" \
		"SELECT s.* FROM nirvana_program.programSchedules s WHERE s.deletedAt IS NULL AND s.programId = ${program_id:-0} AND s.status = 'ACTIVE' AND s.operationStartDate >= CURDATE() ORDER BY s.operationStartDate, s.startTime LIMIT 100"
}

# ── 쿼리 요약 ────────────────────────────────────────────
# performance_schema 쿼리 묶음(digest)별 총 시간 상위. 단계마다 저장하고 비운다
dump_digest() {
	local file=$1
	{
		echo "| 스키마 | 횟수 | 평균 ms | 최대 ms | 총 초 | 평균 검사 행 | 평균 결과 행 | 쿼리 |"
		echo "|---|---|---|---|---|---|---|---|"
		mysql_q -e "SELECT SCHEMA_NAME, COUNT_STAR, ROUND(AVG_TIMER_WAIT / 1e9, 2), ROUND(MAX_TIMER_WAIT / 1e9, 1),
			ROUND(SUM_TIMER_WAIT / 1e12, 1), ROUND(SUM_ROWS_EXAMINED / COUNT_STAR), ROUND(SUM_ROWS_SENT / COUNT_STAR),
			REPLACE(LEFT(DIGEST_TEXT, 220), '|', '/')
			FROM performance_schema.events_statements_summary_by_digest
			WHERE SCHEMA_NAME IN ('nirvana_program', 'nirvana_temple', 'nirvana_booking')
			ORDER BY SUM_TIMER_WAIT DESC LIMIT 12" | awk -F'\t' '{printf "| %s | %s | %s | %s | %s | %s | %s | `%s` |\n", $1,$2,$3,$4,$5,$6,$7,$8}'
	} > "$file"
	mysql_q -e "TRUNCATE TABLE performance_schema.events_statements_summary_by_digest"
}

# 느린 쿼리 로그(mysql.slow_log) 요약: UUID·문자열 값을 ?로 바꾸고 IN 목록을 줄여 묶는다
summarize_slow_log() {
	{
		echo "| 횟수 | 평균 초 | 최대 초 | 평균 검사 행 | 쿼리(값을 ?로) |"
		echo "|---|---|---|---|---|"
		mysql_q -e "SELECT COUNT(*), ROUND(AVG(TIME_TO_SEC(query_time)), 3), ROUND(MAX(TIME_TO_SEC(query_time)), 3), ROUND(AVG(rows_examined)), q
			FROM (SELECT query_time, rows_examined, REPLACE(LEFT(REGEXP_REPLACE(REGEXP_REPLACE(CONVERT(sql_text USING utf8mb4),
			\"'[^']*'\", '?'), '([?], ?)+[?]', '?…'), 220), '|', '/') AS q FROM mysql.slow_log
			WHERE db IN ('nirvana_program', 'nirvana_temple', 'nirvana_booking')) s GROUP BY q ORDER BY COUNT(*) DESC LIMIT 12" \
			| awk -F'\t' '{printf "| %s | %s | %s | %s | `%s` |\n", $1,$2,$3,$4,$5}'
	} > "$OUT_DIR/slow-queries.md"
}

slow_log_on() {
	mysql_q -e "SET GLOBAL log_output = 'TABLE'; SET GLOBAL long_query_time = $SLOW_QUERY_SEC; SET GLOBAL slow_query_log = 'ON';
		TRUNCATE TABLE mysql.slow_log"
}

slow_log_off() {
	mysql_q -e "SET GLOBAL slow_query_log = 'OFF'; SET GLOBAL long_query_time = 10; SET GLOBAL log_output = 'FILE'"
}

# ── k6 실행 ──────────────────────────────────────────────
run_k6() {
	local name=$1
	shift
	echo "$name" > "$OUT_DIR/.stage"
	env "$@" MAX_ERROR_RATE="$MAX_ERROR_RATE" STAGE_TAG="$name" \
		k6 run --summary-export "$OUT_DIR/$name-summary.json" "$ROOT/perf/k6/browse-only.js" > "$OUT_DIR/$name-k6.txt" 2>&1 &
	local pid=$!
	echo "$pid" > "$K6_PID_FILE"
	wait "$pid"
	local code=$?
	rm -f "$K6_PID_FILE"
	echo "" > "$OUT_DIR/.stage"
	return $code
}

# 단계 요약 JSON → 표 한 줄 + 무너짐 판정. 인자: 이번 요약, 앞 단계 요약, 목표 rps, 시작 rps, 올림 초, 유지 초
evaluate() {
	python3 - "$1" "${2:-}" "$3" "$4" "$5" "$6" "$MAX_ERROR_RATE" "$P95_JUMP" "$P95_FLOOR_MS" "$MAX_DROP_RATE" << 'PY'
import json, sys
cur_file, prev_file = sys.argv[1], sys.argv[2]
rate, start, ramp_s, hold_s, max_err, jump, floor, max_drop = map(float, sys.argv[3:])
steps = ['home_programs', 'home_temples', 'search', 'temple_search', 'detail', 'temple_detail', 'schedules', 'availability', 'temple_programs']
def load(path):
    try:
        return json.load(open(path))['metrics']
    except Exception:
        return None
cur, prev = load(cur_file), load(prev_file) if prev_file else None
if cur is None:
    print('| 요약 없음 |||||'); print('COLLAPSE 요약 파일 없음'); sys.exit()
reasons, cells = [], []
for step in steps:
    trend, fail = cur.get(f'step_{step}'), cur.get(f'step_failed{{step:{step}}}')
    if not trend:
        continue
    err = fail['value'] if fail else 0
    p95 = trend.get('p(95)', 0)
    cells.append(f"{step} {p95:.0f}ms" + (f"/실패 {err:.1%}" if err else ''))
    if err > max_err:
        reasons.append(f'{step} 실패율 {err:.2%} > {max_err:.0%}')
    if prev and prev.get(f'step_{step}'):
        before = prev[f'step_{step}'].get('p(95)', 0)
        if p95 >= floor and before > 0 and p95 >= before * jump:
            reasons.append(f'{step} p95 {before:.0f}→{p95:.0f}ms ({p95 / before:.1f}배)')
done = cur.get('iterations', {}).get('count', 0)
dropped = cur.get('dropped_iterations', {}).get('count', 0)
expected = (start + rate) / 2 * ramp_s + rate * hold_s
drop_rate = dropped / max(1, done + dropped)
if drop_rate > max_drop:
    reasons.append(f'목표만큼 못 보냄 {drop_rate:.1%} (dropped {dropped})')
p95_all = cur.get('http_req_duration', {}).get('p(95)', 0)
hold_rate = (done - (start + rate) / 2 * ramp_s) / hold_s if hold_s else 0
print(f"| {done:,}/{expected:,.0f} ({done / max(1, expected):.0%}) | 유지 구간 약 {hold_rate:.0f}/s | {p95_all:.0f}ms | {dropped} | " + ' · '.join(cells) + ' |')
print('COLLAPSE ' + '; '.join(reasons) if reasons else 'OK')
PY
}

seconds() { python3 -c "import re,sys; v=sys.argv[1]; m=re.fullmatch(r'(\d+)(ms|s|m|h)', v); print(int(m[1]) * {'ms': 0.001, 's': 1, 'm': 60, 'h': 3600}[m[2]])" "$1"; }

cleanup() {
	[[ -n "${SAMPLER_PID:-}" ]] && kill "$SAMPLER_PID" 2> /dev/null
	[[ -n "${DOCKER_SAMPLER_PID:-}" ]] && kill "$DOCKER_SAMPLER_PID" 2> /dev/null
	pkill -P $$ 2> /dev/null || true
	slow_log_off
}
trap cleanup EXIT

# ── 1. 재기동 (느린 쿼리 로그는 새 연결부터 적용되므로 켠 뒤에 띄운다) ─────
log "결과 폴더: $OUT_DIR"
log "[1] 느린 쿼리 로그 켬(${SLOW_QUERY_SEC}초, loadtest-mysql) + 서비스 재기동"
"$SCRIPT_DIR/stop.sh" > /dev/null
slow_log_on
"$SCRIPT_DIR/start.sh" >> "$OUT_DIR/run.log" 2>&1 || { log "기동 실패 (run.log)"; exit 1; }
for svc in 8083 8084 8000; do
	curl -sf "http://127.0.0.1:$svc/actuator/health" | grep -q '"UP"' || { log "포트 $svc 헬스 실패"; exit 1; }
done

# ── 2. 큰 카탈로그 확인 ──────────────────────────────────
large=$(mysql_q -e "SELECT COUNT(*) FROM nirvana_program.programs WHERE uuid LIKE '1c000000-%'")
if [[ "${large:-0}" -eq 0 && "$SEED_LARGE" == "true" ]]; then
	log "[2] 큰 카탈로그 없음 → SEED_SCALE=large seed.sh"
	SEED_SCALE=large "$SCRIPT_DIR/seed.sh" | tee -a "$OUT_DIR/run.log" || { log "시드 실패"; exit 1; }
else
	log "[2] 큰 카탈로그 프로그램 ${large}개 (SEED_LARGE=$SEED_LARGE)"
fi
data_line=$(mysql_q -e "SELECT CONCAT('사찰 ', (SELECT COUNT(*) FROM nirvana_temple.temples), '(판매 중 ',
	(SELECT COUNT(*) FROM nirvana_temple.temples WHERE status = 'ACTIVE'), ') · 프로그램 ', (SELECT COUNT(*) FROM nirvana_program.programs),
	'(판매 중 ', (SELECT COUNT(*) FROM nirvana_program.programs WHERE status = 'ACTIVE' AND adminSuspended = 0), ') · 회차 ',
	(SELECT COUNT(*) FROM nirvana_program.programSchedules))")

# ── 3. EXPLAIN ──────────────────────────────────────────
log "[3] EXPLAIN 저장 (explain.md)"
write_explain

# ── 4. 데우기 + 풀 이름 확인 ─────────────────────────────
log "[4] 데우기 (${WARMUP_RATE} rps, $WARMUP_DURATION)"
run_k6 warmup RATE="$WARMUP_RATE" START_RATE=1 RAMP=5s DURATION="$WARMUP_DURATION" ABORT_ON_FAIL=false || true
# 지역 목록은 사찰 DB만 쓰므로 사용 횟수가 는 풀이 사찰 풀이다. 나머지 중 많이 쓴 쪽이 프로그램, 적은 쪽이 여권 풀
declare -a before after
for n in 1 2 3; do before[n]=$(usage_count "HikariPool-$n"); done
for _ in $(seq 1 20); do curl -s -o /dev/null http://127.0.0.1:8084/api/v1/regions; done
for n in 1 2 3; do after[n]=$(usage_count "HikariPool-$n"); done
pool_map=$(python3 -c "
import sys
b, a = [float(x or 0) for x in sys.argv[1:4]], [float(x or 0) for x in sys.argv[4:7]]
temple = max(range(3), key=lambda i: a[i] - b[i])
rest = sorted([i for i in range(3) if i != temple], key=lambda i: -a[i])
print(f'pool{temple + 1}=사찰(temple), pool{rest[0] + 1}=프로그램(program), pool{rest[1] + 1}=여권(passport)')" \
	"${before[1]}" "${before[2]}" "${before[3]}" "${after[1]}" "${after[2]}" "${after[3]}")
log "  풀: $pool_map"
mysql_q -e "TRUNCATE TABLE performance_schema.events_statements_summary_by_digest; TRUNCATE TABLE mysql.slow_log"

{
	echo "# 조회 전용 측정 $(date '+%Y-%m-%d %H:%M')"
	echo
	echo "- 데이터: $data_line"
	echo "- 계단(초당 요청 수): $STAGE_RATES, 단계마다 앞 단계 값에서 $STAGE_RAMP 동안 올리고 $STAGE_DURATION 유지"
	echo "- 무너짐 기준: 요청 종류별 실패율 > $MAX_ERROR_RATE, p95가 앞 단계의 ${P95_JUMP}배 이상(${P95_FLOOR_MS}ms 이상일 때), 목표만큼 못 보낸 비율 > $MAX_DROP_RATE"
	echo "- 노트북 보호: 여유 메모리 < ${GUARD_MIN_FREE_MB}MB 또는 k6 메모리 > ${GUARD_MAX_K6_MB}MB 가 ${GUARD_SECONDS}초"
	echo "- metrics.csv 풀 열: $pool_map"
	echo
	echo "## 1. 계단"
	echo
	echo "| 목표 rps | 결과 | 보낸 요청/목표 | 처리량 | 전체 p95 | 못 보낸 반복 | 요청 종류별 p95 |"
	echo "|---|---|---|---|---|---|---|"
} > "$REPORT"

sample_metrics &
SAMPLER_PID=$!
sample_docker &
DOCKER_SAMPLER_PID=$!

# ── 5. 계단 ─────────────────────────────────────────────
log "[5] 계단: $STAGE_RATES rps"
ramp_s=$(seconds "$STAGE_RAMP")
hold_s=$(seconds "$STAGE_DURATION")
prev_summary=""
prev_rate=$WARMUP_RATE
stable_rate=0
stop_reason="모든 단계 통과"
last_stage=""
for rate in $STAGE_RATES; do
	log "  단계 ${rate} rps 시작"
	run_k6 "stage-$rate" RATE="$rate" START_RATE="$prev_rate" RAMP="$STAGE_RAMP" DURATION="$STAGE_DURATION"
	code=$?
	last_stage="stage-$rate"
	dump_digest "$OUT_DIR/stage-$rate-queries.md"
	result=$(evaluate "$OUT_DIR/stage-$rate-summary.json" "$prev_summary" "$rate" "$prev_rate" "$ramp_s" "$hold_s")
	row=$(echo "$result" | head -1)
	verdict=$(echo "$result" | tail -1)
	if [[ -f "$GUARD_FLAG" ]]; then
		echo "| $rate | 노트북 한계로 중단 ($(cat "$GUARD_FLAG")) $row" >> "$REPORT"
		stop_reason="${rate} rps에서 노트북 한계로 중단 ($(cat "$GUARD_FLAG")). 서비스 한계가 아님"
		log "  $stop_reason"
		break
	fi
	if [[ "$verdict" != "OK" || $code -eq 99 ]]; then
		[[ $code -eq 99 && "$verdict" == "OK" ]] && verdict="COLLAPSE k6 임계값 초과로 단계 중 중단"
		echo "| $rate | 무너짐: ${verdict#COLLAPSE } $row" >> "$REPORT"
		stop_reason="${rate} rps에서 무너짐: ${verdict#COLLAPSE }"
		log "  $stop_reason"
		break
	fi
	echo "| $rate | 통과 $row" >> "$REPORT"
	stable_rate=$rate
	prev_rate=$rate
	prev_summary="$OUT_DIR/stage-$rate-summary.json"
done
kill "$SAMPLER_PID" "$DOCKER_SAMPLER_PID" 2> /dev/null
SAMPLER_PID=""
DOCKER_SAMPLER_PID=""
log "  안정 rps: $stable_rate ($stop_reason)"

# ── 6. 느린 쿼리 요약·보고서 ─────────────────────────────
log "[6] 느린 쿼리 요약"
summarize_slow_log
slow_total=$(mysql_q -e "SELECT COUNT(*) FROM mysql.slow_log WHERE db IN ('nirvana_program', 'nirvana_temple', 'nirvana_booking')")
{
	echo
	echo "- 멈춘 이유: $stop_reason"
	echo "- 안정 rps(마지막 통과 단계): $stable_rate"
	echo
	echo "## 2. 마지막 단계($last_stage) 쿼리 총 시간 상위 (performance_schema)"
	echo
	[[ -n "$last_stage" ]] && cat "$OUT_DIR/$last_stage-queries.md"
	echo
	echo "## 3. 느린 쿼리 로그 (${SLOW_QUERY_SEC}초 이상, 계단 전체 ${slow_total:-0}건)"
	echo
	cat "$OUT_DIR/slow-queries.md"
	echo
	echo "## 4. EXPLAIN"
	echo
	echo "측정 전에 저장: explain.md (홈 목록·검색·지역·날짜·사찰 목록·회차)"
	echo
	echo "파일: stage-*-summary.json(k6 요약), stage-*-k6.txt(k6 출력), stage-*-queries.md(단계별 쿼리 상위), metrics.csv(2초 지표), docker-stats.csv(10초 자원), explain.md, run.log"
} >> "$REPORT"

if [[ "$STOP_AFTER" == "true" ]]; then
	"$SCRIPT_DIR/stop.sh" >> "$OUT_DIR/run.log"
fi
log "끝. 보고서: $REPORT"
