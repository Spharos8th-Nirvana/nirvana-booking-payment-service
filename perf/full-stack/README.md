# 전체 흐름 로컬 부하 테스트 (#166)

로컬에 게이트웨이·인증·회원·프로그램(사찰)·예약(결제 포함)·Eureka를 모두 띄우고, k6로
"로그인 → 홈 목록 → 상세 → 예약 화면 → 예약 → 결제 대상 대기 → 결제 준비 → (승인 → 확정 대기)"에 부하를 건다.
어디가 먼저 막히는지 찾는 것이 목적이다. 모든 요청은 게이트웨이(`localhost:8000`)로 보낸다.

- 다른 서비스 레포는 `$LOCAL_STACK`(기본 `~/nirvana/local-stack`)에 develop을 **읽기 전용**으로 받아 jar만 만든다. 코드는 고치지 않는다.
- 비밀값(DB 비밀번호, JWT 키, 내부 토큰, 시험 계정 비밀번호)은 `$LOCAL_STACK/env/secrets.env`에만 있다. 커밋·공유하지 않는다.
- 사용자 기존 컨테이너(`booking-mysql`, `booking-redis`, `community-*`, `msa-kafka-*`)는 쓰지 않고 건드리지 않는다.

## 구성

| 구성 | 주소 | 비고 |
| --- | --- | --- |
| Eureka | `localhost:8761` | 모든 서비스가 `127.0.0.1`로 등록. 게이트웨이가 `lb://`로 찾는다 |
| 게이트웨이 | `localhost:8000` | RS256 공개키로 JWT 검증, Redis 차단 키 확인, `X-Internal-Token`·`X-User-Id`·`X-Account-Type` 부여. 로그인은 IP당 1분 20회 제한 |
| 인증 | `127.0.0.1:8081` | `nirvana_auth`, Redis(세션·로그인 실패 수), RS256 개인키로 서명 |
| 회원 | `127.0.0.1:8082` | `nirvana_member`. 이번 흐름에서는 호출되지 않음(사찰 이벤트만 받음) |
| 예약·결제 | `127.0.0.1:8083` | `nirvana_booking` + `nirvana_payment`(같은 MySQL, 공유 데이터소스) |
| 프로그램·사찰 | `127.0.0.1:8084` | `nirvana_temple`·`nirvana_program`·`nirvana_passport` |
| 가짜 토스 | `127.0.0.1:18090` | 승인까지 잴 때만. `$LOCAL_STACK/fake-toss/fake_toss.py`(파이썬 표준 라이브러리) |
| MySQL | `127.0.0.1:13320` | 컨테이너 `loadtest-mysql` (mysql:8.4, max_connections 1000). 서비스마다 자기 스키마 계정 |
| Redis | `127.0.0.1:16390` | 컨테이너 `loadtest-redis`. 게이트웨이·인증·예약이 같이 쓴다(차단 키를 인증이 쓰고 게이트웨이가 읽음) |
| Kafka | `localhost:19092` | 컨테이너 `loadtest-kafka` 단일 브로커(자동 토픽 생성). 토픽 이름이 코드에 고정이라 사용자 `msa-kafka`와 섞이지 않게 따로 둔다 |

Config Server는 쓰지 않는다(게이트웨이는 `spring.cloud.config.enabled=false`). 서비스 설정은 모두 `start.sh`의 실행 인자로 준다.
공통으로 로그는 WARN, `/actuator/health`·`/actuator/metrics`를 열고, Tomcat 지표(`server.tomcat.mbeanregistry.enabled`)를 켠다.

## 파일

| 파일 | 하는 일 |
| --- | --- |
| `build-all.sh` | 서비스 레포를 `$LOCAL_STACK`에 받고(없을 때) 6개 jar를 만든다. GitHub Packages는 `gh` 토큰을 그때만 쓴다 |
| `setup.sh` | 처음 한 번: 비밀값 생성 → 컨테이너 → 팀 DDL·계정 → 첫 기동(Hibernate update로 빠진 칸 보충) → `sql/schema-fixes.sql` → 시드 |
| `start.sh` / `stop.sh` | 서비스 기동(Eureka → 인증·회원·프로그램·예약 → 게이트웨이, 헬스 확인) / 중지. `ONLY="booking"`으로 일부만, `EXTRA_BOOKING_ARGS="..."`로 설정 실험 |
| `seed.sh`, `seed/generate-seed.py` | 시험 사용자(기본 2만 명), 사찰 20·프로그램 100·회차 500(정원 10만), 환불 규정, 공통 약관 |
| `reset.sh` | 측정으로 생긴 예약·결제 데이터 삭제, 좌석 0, Redis 비움 (시드는 남김) |
| `sql/schema-fixes.sql` | 팀 DDL(11/23)에 없는 enum 값 보정(결제 거래 상태, 계정 `PENDING_REGISTRATION`) |
| `run-night.sh` | 밤 측정 한 번에: 재기동 → 데우기 → 계단 → 2만 명 → (선택) #165 → 정리 |
| `../k6/full-flow.js` | k6 전체 흐름 스크립트 |

`$LOCAL_STACK/start.sh`, `stop.sh`, `build-all.sh`는 이 폴더의 스크립트를 부르는 얇은 래퍼다.

## 처음 준비

```bash
perf/full-stack/build-all.sh     # 레포 받기 + jar 빌드 (약 3분)
perf/full-stack/setup.sh         # 컨테이너·DDL·시드. 끝나면 서비스가 떠 있다
```

- 팀 DDL 위치는 `SCHEMA_DIR`(기본 `~/nirvana/nirvana-app/db/schema`). DDL이 엔티티보다 오래돼 첫 기동만 Hibernate `update`로 빠진 칸·테이블을 채운다
  (프로그램 서비스는 JPA 설정을 코드에서 고정하므로 `-Djakarta.persistence.schema-generation.database.action=update` 시스템 속성으로 넣는다).
  `update`가 못 고치는 enum 값은 `sql/schema-fixes.sql`로 고친다.

## 시드

| 데이터 | 넣는 방법 |
| --- | --- |
| 시험 사용자 `loadtest-00001@loadtest.local` ~ `loadtest-20000@…` | `nirvana_auth.userAccounts`에 SQL(ACTIVE). 비밀번호는 `secrets.env`의 `TEST_USER_PASSWORD`, BCrypt 해시는 실행할 때만 만든다 |
| 사찰·환불 규정·프로그램·회차 | `nirvana_temple`·`nirvana_program`에 SQL + 같은 트랜잭션처럼 `outboxEvents`(PENDING)에 `TempleUpserted`·`CancellationPolicyActivated`·`ProgramUpserted`·`ScheduleCreated` |
| 예약 사본(`templeGates`, `policyReferences`, `programReferences`, `scheduleInventory`) | **직접 넣지 않는다.** 프로그램 서비스 발행기가 Kafka로 보내고 예약이 받아 채운다. `seed.sh`가 다 채워질 때까지 기다린다 |
| 공통 필수 약관 | `nirvana_booking.bookingTerms` (예약 소유 데이터라 SQL) |

UUID 앞자리로 구분한다: 사용자 `01000000-`, 사찰 `0a000000-`, 환불 규정 `0b000000-`, 프로그램 `0c000000-`, 회차 `0d000000-`, 약관 `0e000000-`.

## k6 흐름 (`perf/k6/full-flow.js`)

프론트(nirvana-frontend develop)가 실제로 부르는 경로·쿼리를 따른다. 로그인한 사용자는 공개 조회에도 토큰을 붙인다(프론트와 같음).

| 단계(태그 `step`) | 호출 |
| --- | --- |
| `login` | `POST /api/v1/auth/login` (VU마다 1번, 토큰 10분 재사용. 사용자마다 다른 `X-Forwarded-For`로 IP당 로그인 제한을 피함) |
| `home` | `GET /api/v1/programs?size=100` + `GET /api/v1/temples?sort=NAME_ASC&size=100` 동시 |
| `detail` | `GET /api/v1/programs/{id}` → (`/temples/{id}`, `/programs/{id}/schedules?size=100`, `/bookings/availability?programUuid&from&to(89일)`) 동시 → `GET /api/v1/programs?size=100&templeUuid=` |
| `booking_page` | 상세의 앞 4개 호출 다시 + `GET /api/v1/booking-terms?programUuid=` |
| `booking` | `POST /api/v1/bookings` (프론트 미연결이라 API 계약대로, 성인 1명) |
| `target_wait` | 예약 직후 결제 준비를 200ms마다 다시 보내 `409 PAYMENT_TARGET_NOT_READY`가 아닐 때까지 걸린 시간 (Kafka 경유) |
| `prepare` | `POST /api/v1/bookings/{id}/payments` `{"method":"CARD"}` |
| `approve` (APPROVE=true) | `POST /api/v1/payments/{paymentUuid}/confirm` `{paymentKey, orderId, amount}` (paymentKey는 k6가 만든 값) |
| `confirm_wait` (APPROVE=true) | `GET /api/v1/bookings/{id}`를 300ms마다 읽어 `CONFIRMED`가 될 때까지 |

단계 사이 1~3초 쉰다(`THINK_MIN_S`, `THINK_MAX_S`). 메트릭: `step_<단계>`(Trend), `step_failed{step}`(Rate), `flow_duration`, `flow_completed`,
`payment_approve_duration`, `booking_confirm_wait`, `prepare_5xx`, `approve_5xx`, `payment_target_wait_timeout`, `booking_confirm_wait_timeout`, `login_rate_limited`.
실패율 기준은 `MAX_ERROR_RATE`(0.05), 결제 준비만 `PREPARE_MAX_ERROR_RATE`(0.2, 알려진 deadlock 500 때문), 넘으면 30초 뒤부터 멈춘다(`ABORT_ON_FAIL`).

| 환경변수 | 기본값 | 뜻 |
| --- | --- | --- |
| `TEST_USER_PASSWORD` | 없음(필수) | `secrets.env` 값 |
| `MODE` | `stairs` | `stairs`(STAGES 계단), `constant`(VUS를 RAMP 동안 올려 DURATION 유지), `shared`(VUS가 TOTAL_USERS명을 한 번씩) |
| `STAGES` / `RAMP` | `10:1m,50:1m,100:1m,200:1m` / `20s` | stairs 모드 |
| `VUS`, `DURATION`, `TOTAL_USERS`, `MAX_DURATION` | 10, 1m, USERS, 2h | constant·shared 모드 |
| `APPROVE` | `false` | `true`면 승인·확정 대기까지 (가짜 토스 필요) |
| `USERS`, `USER_OFFSET` | 20000, 0 | 시드한 사용자 수, 시작 번호 |
| `BASE_URL` | `http://localhost:8000` | 게이트웨이 |

짧게 확인:

```bash
set -a; source ~/nirvana/local-stack/env/secrets.env; set +a
MODE=constant VUS=3 RAMP=1s DURATION=25s APPROVE=true k6 run perf/k6/full-flow.js
```

## 결제 승인: 가짜 토스

승인까지 잴 때 진짜 토스를 부르지 않게 **가짜 토스 서버**를 띄우고, 예약·결제 앱은 **토스 주소 한 줄만 설정값으로 바꾼 측정용 jar**를 쓴다.

- 측정 jar: `$LOCAL_STACK/booking-payment-patched/`에 develop을 따로 받아 `TossCardPaymentAdapter`의 고정 주소 `https://api.tosspayments.com`을
  `${payment.toss.base-url:https://api.tosspayments.com}`으로 읽게 한 것만 다르다. 패치는 `$LOCAL_STACK/patches/toss-base-url.diff`. **이 레포에는 커밋하지 않는다.**
- 가짜 토스는 `POST /v1/payments/confirm`(DONE·approvedAt), `GET /v1/payments/{key}`, `GET /v1/payments/orders/{orderId}`, `POST /v1/payments/{key}/cancel`만 흉내 낸다.
  응답 지연 0.3~0.8초(`FAKE_TOSS_DELAY_MIN/MAX`), 스레드 서버, `GET /__stats`로 경로별 요청 수.
- 시크릿은 더미(`test_` 접두어만 맞춤). 진짜 토스로 나가면 인증 실패로 승인이 모두 실패하므로, 승인이 성공했다면 가짜 토스로 간 것이다.
- `FAKE_TOSS=true BOOKING_JAR=<측정 jar> start.sh`는 jar에 `payment.toss.base-url` 설정이 없으면 기동을 멈춘다. `run-night.sh`는 데우기에서 가짜 토스 승인 수와 확정 예약이 1건 이상인지 확인하고, 아니면 멈춘다.

```bash
cd ~/nirvana/local-stack/booking-payment-patched && git apply ../patches/toss-base-url.diff   # 새로 받을 때
NIRVANA_PACKAGES_USER=$(gh api user -q .login) NIRVANA_PACKAGES_TOKEN=$(gh auth token) bash ./gradlew bootJar -x test
```

## 밤 실행

```bash
perf/full-stack/run-night.sh
```

1. 서비스 재기동(가짜 토스 + 측정 jar), 헬스 확인, 시험 계정 수 확인(모자라면 시드)
2. 초기화 → 데우기(VU 5, 40초) → 가짜 토스 승인·확정 확인 → 초기화
3. 계단: `STAGE_VUS`(기본 10 50 100 200 500 1000 1500 2000 3000 4000 5000)를 단계마다 k6 한 번(30초 올림 + 2분 유지).
   **무너짐** = 단계 실패율 5% 초과(결제 준비 20%) 또는 어떤 단계 p95가 앞 단계의 3배 이상(100ms 이상일 때). 무너지면 그 단계에서 멈춘다.
   단계마다 아웃박스가 빌 때까지 기다린 뒤 확정 수 = 승인 성공 수를 확인하고 초기화한다.
4. 2만 명 전체 흐름: 안정 VU(최대 2,000)가 2만 명을 나눠 한 명씩 1회(`shared-iterations`). 총 소요 시간·처리량·단계별 p95·실패율.
5. (선택) #165 `perf/k6/run-booking-to-prepare.sh`가 있으면 그대로 부른다(`SCRIPT_165`, 앱 직접·`MYSQL_CONTAINER=loadtest-mysql`). 없으면 건너뛴다.
6. 초기화, 서비스 중지(컨테이너는 남김).

측정 중 2초마다 `metrics.csv`: 노트북 CPU·여유 메모리·k6 메모리, 서비스별 hikari active/pending, tomcat busy, heap, CPU, 게이트웨이 요청 누적(수·총 시간 → 평균 응답 시간),
Redis 연결·초당 명령, MySQL Threads_connected/running·행 잠금 대기. 10초마다 `docker-stats.csv`(컨테이너·자바 프로세스 CPU·메모리).
**노트북 보호**: 여유 메모리 1GB 미만 또는 k6 메모리 4GB 초과가 30초 이어지면 k6를 멈추고 "노트북 한계로 중단"으로 적는다(서비스 한계와 구분).

결과: `$LOCAL_STACK/results/night-<시각>/report.md`(단계 표, 멈춘 이유, 수 확인), `stage-*-summary.json`, `stage-*-k6.txt`, `metrics.csv`, `docker-stats.csv`, `run.log`.

## 측정 전에 끌 것

| 끌 것 | 이유 |
| --- | --- |
| IntelliJ, 다른 Gradle 데몬(`./gradlew --stop`), 사용자 서비스 앱 | 같은 포트(8081~8084, 8000, 8761)와 CPU·메모리 |
| 브라우저 탭, Slack·Discord, Docker의 다른 컨테이너(`community-*`, `booking-*`, `msa-kafka-*`는 데이터 보존하고 stop만) | CPU·메모리. 노트북 16GB에 JVM 6개 + MySQL + Kafka + k6 |
| Time Machine·Spotlight 색인, 절전 | 측정 중 디스크·CPU 튐, 잠자기 |
| 전원 연결 | 배터리 모드 CPU 제한 |

## 한계

- 노트북 한 대에서 k6와 모든 서비스가 CPU·메모리를 나눠 쓴다. 수치는 같은 환경끼리만 비교한다. macOS 임시 포트(약 16,000개)도 상한이다.
- DB는 팀 DDL + Hibernate update + enum 보정이라 인덱스가 운영 DB와 다를 수 있다(update는 인덱스를 거의 만들지 않음).
- 결제 승인은 가짜 토스(지연 0.3~0.8초 고정 범위)라 실제 PG 지연·실패는 반영하지 않는다.
- 예약 생성(`POST /api/v1/bookings`)은 프론트에 아직 연결 전이라 API 계약대로 보낸다.
