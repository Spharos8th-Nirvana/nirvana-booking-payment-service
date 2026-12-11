#!/usr/bin/env bash
# start.sh로 띄운 서비스를 끈다. KEEP_CONTAINERS=false면 loadtest-* 컨테이너도 멈춘다(데이터는 남김).
# 사용자 컨테이너(booking-mysql, booking-redis, community-*, msa-kafka-*)는 건드리지 않는다.
set -uo pipefail
HERE="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
RUN_DIR="$HERE/run"
KEEP_CONTAINERS="${KEEP_CONTAINERS:-true}"

for name in gateway booking program member auth eureka faketoss; do
	pid_file="$RUN_DIR/$name.pid"
	[[ -f "$pid_file" ]] || continue
	pid=$(cat "$pid_file")
	if kill -0 "$pid" 2> /dev/null; then
		kill "$pid"
		for _ in $(seq 1 20); do kill -0 "$pid" 2> /dev/null || break; sleep 1; done
		kill -0 "$pid" 2> /dev/null && kill -9 "$pid"
		echo "$name 중지 (pid $pid)"
	fi
	rm -f "$pid_file"
done

if [[ "$KEEP_CONTAINERS" == "false" ]]; then
	docker stop loadtest-mysql loadtest-redis loadtest-kafka > /dev/null 2>&1 && echo "loadtest-* 컨테이너 중지"
fi
