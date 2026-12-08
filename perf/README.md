# 예약 신청 부하 테스트 (k6)

정원 1석 회차에 서로 다른 사용자가 동시에 예약을 신청할 때(BK-07) 처리량, 응답 시간, 응답 코드 분포를 잰다.
게이트웨이를 거치지 않고 앱(`localhost:8083`)에 바로 보낸다.

## 파일

| 파일 | 하는 일 |
| --- | --- |
| `k6/booking-place.js` | `POST /api/v1/bookings` 부하 스크립트. 요청마다 다른 사용자 UUID와 `Idempotency-Key`를 쓴다 |
| `sql/load-test-seed.sql` | 정원 1석 회차 `44444444-0000-0000-0000-000000000080`을 넣는다 (`db/local-seed.sql` 다음에 실행) |
| `sql/load-test-reset.sql` | 그 회차의 예약·참가자·약관 동의·상태 이력·신청 이벤트를 지우고 좌석을 0으로 되돌린다 |
| `sql/load-test-check.sql` | 정원, `reservedCount`, 예약 수, 이벤트 수를 보여 준다. 셋 다 정원 이하여야 한다 |

## 준비

1. README의 "로컬 DB"대로 MySQL과 `db/local-seed.sql`을 준비한다.
2. 측정 회차를 넣는다.

   ```bash
   docker exec -i booking-mysql mysql -ubooking -pbooking nirvana_booking < perf/sql/load-test-seed.sql
   ```

3. 레포 루트 `.env`에 `DB_USERNAME`, `DB_PASSWORD`, `INTERNAL_TOKEN_SECRET`(32자 이상)을 넣는다. `.env`는 커밋하지 않는다.
4. 로그가 병목이 되지 않게 SQL 출력과 요청별 경고 로그를 끄고 앱을 띄운다. 커넥션 풀 크기는 마지막 인자로 바꾼다.

   ```bash
   ./gradlew bootRun --args='--spring.profiles.active=local --spring.jpa.hibernate.ddl-auto=none \
     --spring.jpa.show-sql=false --logging.level.root=WARN \
     --logging.level.com.nirvana.bookingpayment.global.exception=ERROR \
     --management.endpoints.web.exposure.include=health,metrics --server.tomcat.mbeanregistry.enabled=true \
     --spring.datasource.hikari.maximum-pool-size=10'
   ```

   `metrics`를 열면 `/actuator/metrics/hikaricp.connections.pending`, `hikaricp.connections.acquire`, `tomcat.threads.busy`로 대기 상태를 볼 수 있다.

## 실행

시나리오마다 먼저 초기화한다. 같은 조건에서 비교하려면 앱을 띄운 뒤 한 번 가볍게 돌려 JIT를 데운다.

```bash
docker exec -i booking-mysql mysql -ubooking -pbooking nirvana_booking < perf/sql/load-test-reset.sql

# 1,000명이 한 번에 신청 (VU 1,000개가 1번씩)
INTERNAL_TOKEN=<INTERNAL_TOKEN_SECRET 값> USERS=1000 k6 run --summary-export result.json perf/k6/booking-place.js

# 20,000건을 VU 5,000개가 나눠 최대한 빨리 신청
INTERNAL_TOKEN=<값> USERS=20000 MODE=shared VUS=5000 k6 run perf/k6/booking-place.js

docker exec -i booking-mysql mysql -ubooking -pbooking nirvana_booking < perf/sql/load-test-check.sql
```

## 환경변수

| 이름 | 기본값 | 뜻 |
| --- | --- | --- |
| `INTERNAL_TOKEN` | 없음(필수) | 앱의 `INTERNAL_TOKEN_SECRET`과 같은 값. `X-Internal-Token`으로 보낸다 |
| `BASE_URL` | `http://localhost:8083` | 앱 주소 |
| `USERS` | `1000` | 총 신청 수(= 서로 다른 사용자 수) |
| `MODE` | `burst` | `burst`: VU를 `USERS`개 띄워 한 번씩 동시에 보낸다. `shared`: VU `VUS`개가 `USERS`건을 나눠 보낸다 |
| `VUS` | `USERS` | `shared`일 때 VU 수 |
| `CAPACITY` | `1` | 성공(201)이 이 수를 넘으면 k6 임계값 실패로 끝난다 |
| `SCHEDULE_UUID`, `PROGRAM_UUID`, `TERMS_UUID` | 시드 값 | 신청할 회차·프로그램·동의할 약관 |
| `REQUEST_TIMEOUT` | `60s` | 요청 하나의 제한 시간 |
| `RUN_ID` | 현재 시각(16진수) | 사용자 UUID 앞 8자리. 16진수 8자리 이하. 실행마다 바꿔야 이전 멱등키와 겹치지 않는다 |

## 결과 읽기

- `booking_created`: 201 수. 정원(1)을 넘으면 안 된다.
- `booking_seats_insufficient`: 409 `SCHEDULE_SEATS_INSUFFICIENT` 수. 정원이 찬 뒤의 정상 응답이다.
- `booking_other_4xx`, `booking_5xx`: 예상 밖 응답. 본문을 경고 로그로 남긴다.
- `booking_transport_error`: 응답을 못 받은 요청(연결 실패, 타임아웃).
- `http_req_failed`: 201·409 외의 비율.

## 한 노트북에서 잴 때 한계

- macOS 임시 포트는 16,384개(49152~65535)라 한 클라이언트가 동시에 열 수 있는 연결이 그보다 적다. 톰캣 기본 `max-connections`는 8,192다. 그래서 2만 명을 VU 2만 개로 한꺼번에 띄우지 않고 `MODE=shared`로 VU 수를 줄여 보낸다.
- k6 VU 하나가 메모리를 약 0.2MB 쓴다(2,000 VU에 약 480MB). k6, 앱, MySQL, Kafka가 CPU와 메모리를 나눠 쓰므로 수치는 같은 환경끼리만 비교한다.
