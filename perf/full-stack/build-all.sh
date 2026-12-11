#!/usr/bin/env bash
# 서비스 레포(develop)를 ${LOCAL_STACK}에 읽기 전용으로 받고(없을 때만) 각 서비스 bootJar를 만든다.
# GitHub Packages(공통 내부 인증 필터) 인증은 gh 로그인 토큰을 그때만 쓴다(파일에 남기지 않음). 받은 레포는 수정·커밋하지 않는다.
set -uo pipefail
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
HERE="${LOCAL_STACK:-$HOME/nirvana/local-stack}"
BOOKING_DIR="${BOOKING_DIR:-$(cd "$SCRIPT_DIR/../.." && pwd)}"
PULL="${PULL:-false}"
mkdir -p "$HERE"
cd "$HERE" || exit 1

for repo in eureka gateway auth member program-temple; do
	dir="nirvana-$repo-service"
	if [[ ! -d "$dir" ]]; then
		gh repo clone "Spharos8th-Nirvana/$dir" -- -q -b develop
	elif [[ "$PULL" == "true" ]]; then
		git -C "$dir" pull -q --ff-only
	fi
done

export NIRVANA_PACKAGES_USER="$(gh api user -q .login)"
export NIRVANA_PACKAGES_TOKEN="$(gh auth token)"
status=0
for d in nirvana-eureka-service nirvana-gateway-service nirvana-auth-service nirvana-member-service \
	nirvana-program-temple-service "$BOOKING_DIR"; do
	log="/tmp/loadtest-build-$(basename "$d").log"
	if (cd "$d" && bash ./gradlew -q bootJar -x test > "$log" 2>&1); then
		echo "빌드 성공: $(basename "$d")"
	else
		echo "빌드 실패: $(basename "$d") ($log)" >&2
		status=1
	fi
done
exit $status
