# nirvana-booking-payment-service

## 서비스 개요

- 목적: 예약과 결제 도메인 기능을 하나의 Spring 애플리케이션에서 담당한다.
- 담당자 / 백업 리뷰어: 미정 — 팀 확인 후 기입
- 소유 데이터와 운영 책임: 세부 데이터 소유 범위와 운영 책임은 팀 확인 후 기입
- API 문서: [Swagger UI](http://localhost:8083/swagger-ui/index.html)
- 기본 포트 / 헬스체크: `8083` (임시) / `GET /actuator/health`

초기 설정 검증용 서비스이며 비즈니스 기능은 아직 구현하지 않았습니다.
포트는 임시값이며 담당자·백업 리뷰어·세부 데이터 소유 범위는 미정입니다.
현재 기본 local 실행에는 JDK 21과 로컬 MySQL(`nirvana_booking` 스키마)이 필요합니다.
헬스 체크: http://localhost:8083/actuator/health
Config Repo 연결 시 서비스 설정 파일 이름: `booking-payment-service.yml` (파일 생성·연동은 별도 작업)

## 서비스 레포 생성 후

서비스 레포를 생성한 뒤에는 다음 항목을 변경합니다.

- Gradle 프로젝트 이름
- Java 패키지
- 시작 클래스 이름
- 애플리케이션 이름
- 실행 포트
- README의 서비스 정보

애플리케이션 이름은 Config Repo의 서비스별 설정 파일 이름과 일치시킵니다.
예시값을 그대로 적용하지 말고 담당 서비스의 이름과 포트를 확인하세요.

## 로컬 실행

- 사전 요구사항은 JDK 21입니다.
- macOS와 Linux: `./gradlew bootRun`
- Windows PowerShell: `.\gradlew.bat bootRun`
- Windows Git Bash: `./gradlew bootRun`
- 기본 local 프로필은 Swagger UI를 활성화합니다.
- 다른 프로필에서는 API 문서와 Swagger UI가 기본으로 비활성화됩니다.

### 로컬 DB (MySQL)

local 프로필은 `localhost:13308`의 `nirvana_booking` 스키마에 접속합니다. 아래 컨테이너 계정(`booking`/`booking`)은 로컬 전용 예시값입니다.

1. MySQL 컨테이너를 실행합니다.

   ```bash
   docker run -d --name booking-mysql -p 13308:3306 \
     -e MYSQL_ROOT_PASSWORD=root \
     -e MYSQL_DATABASE=nirvana_booking \
     -e MYSQL_USER=booking -e MYSQL_PASSWORD=booking \
     mysql:8.0
   ```

2. 스키마 DDL(`nirvana-app/db/schema/07_booking.sql`)을 적용합니다. `<schema-dir>`은 DDL 폴더 경로입니다.

   ```bash
   docker exec -i booking-mysql mysql -ubooking -pbooking nirvana_booking < <schema-dir>/07_booking.sql
   ```

3. (선택) 로컬 테스트 데이터(`db/local-seed.sql`)를 넣습니다. 앱은 이 파일을 자동 실행하지 않습니다. 여러 번 실행해도 되며, 실행할 때마다 아래 값으로 되돌아갑니다.

   ```bash
   docker exec -i booking-mysql mysql -ubooking -pbooking nirvana_booking < db/local-seed.sql
   ```

   | 테이블 | 데이터 |
   | --- | --- |
   | `templeGates` | 사찰 2곳: `…0001` ACTIVE·예약 가능, `…0002` ACTIVE·`statusChanging`(예약 불가) |
   | `programReferences` | 프로그램 3개: 1번 사찰 TEMPLE_STAY(성인 80,000 / 청소년 50,000)·TEMPLE_FOOD(30,000 / 20,000), 2번 사찰 TEMPLE_STAY(70,000 / 40,000). TEMPLE_STAY는 참가자 성별 필수(BK-04) |
   | `policyReferences` | 사찰마다 환불 규정 1개(2개): 7일 전까지 100%, 3일 전까지 50% |
   | `scheduleInventory` | 회차 4개(실행일 기준 30~33일 뒤, 정원/예약 수): 1번 사찰 여유 20/0, 거의 마감 10/9, 마감 5/5. 2번 사찰 여유 20/0(사찰 상태 변경 중이라 예약 거절 시험용) |
   | `bookingTerms` | 공통 약관 3개: `PRIVACY_REQUIRED` 적용 중(필수), `THIRD_PARTY_PROVISION` 적용 예정(필수), `PRIVACY_OPTIONAL` 초안(선택, `effectiveAt` NULL) |

   예약 데이터는 넣지 않습니다. UUID는 파일 안의 고정값(사찰 `11111111-…`, 프로그램 `22222222-…`, 회차 `44444444-…`)을 씁니다.

4. 레포 루트에 `.env`를 만들고 1번의 계정을 넣습니다. `.env`는 커밋하지 않습니다.

   ```bash
   cp .env.example .env   # DB_USERNAME=booking, DB_PASSWORD=booking, INTERNAL_TOKEN_SECRET(32자 이상) 입력
   ```

5. `./gradlew bootRun` 후 `GET /actuator/health`의 `db`가 `UP`인지 확인합니다.

- `DB_USERNAME`, `DB_PASSWORD`는 기본값이 없어 필수입니다. `.env`나 환경변수로 넣습니다(환경변수가 우선).
- `INTERNAL_TOKEN_SECRET`은 게이트웨이와 같은 내부 인증 시크릿입니다. 없거나 32자 미만이면 앱이 뜨지 않습니다.
- `DB_HOST`, `DB_PORT`는 환경변수로 바꿀 수 있습니다(기본값 `localhost`, `13308`).
- JPA `ddl-auto`는 `validate`입니다. 테이블은 DDL로 만들고 애플리케이션이 생성하지 않습니다.

### Kafka (아웃박스 발행)

예약 상태 이벤트는 `outboxEvents`에 예약과 같은 트랜잭션으로 저장되고, 발행기가 Kafka로 보냅니다. (BK-44, 팀 Kafka 규칙 K-11)

1. 보낼 시각이 된 `PENDING` 행의 id를 잠그지 않고 오래된 순으로 고릅니다(묶음 크기의 2배). 같은 예약은 가장 앞 `PENDING` 하나만 고릅니다.
2. 한 트랜잭션에서 그중 아직 보낼 행을 id 순으로 묶음 크기만큼 기본키로 `FOR UPDATE SKIP LOCKED` 잠급니다. 다른 서버가 잠근 행은 건너뛰므로 서버가 여러 대여도 한 이벤트는 한 곳에서만 보냅니다.
3. 묶음을 응답을 기다리지 않고 모두 보낸 뒤, 묶음 전체에 10초 기한을 두고 결과를 저장하고 커밋합니다. 성공은 `PUBLISHED`, 실패는 2^n초(최대 300초) 뒤 다시 보내고 10번째 실패에 `FAILED`로 둡니다. Kafka에 닿지 못한 실패는 횟수에 넣지 않고 이번 실행을 멈춥니다.
4. 묶음이 꽉 찼으면 쉬지 않고 다음 묶음을 보냅니다(한 번 실행에 최대 50묶음). 덜 찼으면 `OUTBOX_DISPATCH_FIXED_DELAY`만큼 쉽니다.

프로듀서는 `acks=all`, `enable.idempotence=true`, `max.in.flight.requests.per.connection=5`라서 재전송해도 같은 파티션(같은 예약 키) 안의 순서가 바뀌지 않습니다. 결과를 저장할 때까지 행을 `PENDING`으로 잠가 두므로 같은 예약의 다음 이벤트는 앞 이벤트가 나간 뒤에야 후보가 됩니다. 그래서 같은 예약의 이벤트는 기록한 순서대로 나갑니다. 보낸 뒤 커밋 전에 앱이 죽으면 다시 보낼 수 있으므로(최소 한 번 전달), 받는 쪽은 `eventId`로 중복을 거릅니다.

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `KAFKA_BOOTSTRAP_SERVERS` | local: `localhost:9092,localhost:9094,localhost:9096` | Kafka 브로커 주소 |
| `BOOKING_LIFECYCLE_TOPIC` | `nirvana.booking.booking-lifecycle` | 예약 상태 이벤트 토픽. 메시지 키는 예약 UUID(`aggregateUuid`) |
| `OUTBOX_DISPATCH_ENABLED` | `true` | `false`면 발행기를 만들지 않아 Kafka에 접속하지 않습니다. 이벤트는 `PENDING`으로 쌓입니다 |
| `OUTBOX_DISPATCH_BATCH_SIZE` | `100` | 한 트랜잭션에서 잠가 한꺼번에 보내는 이벤트 수 |
| `OUTBOX_DISPATCH_FIXED_DELAY` | `PT1S` | 보낼 것이 없거나 묶음이 덜 찼을 때 다음 실행까지 쉬는 시간 |
| `SCHEDULING_POOL_SIZE` | `4` | 배치(`@Scheduled`)가 함께 쓰는 스레드 수. 같은 배치는 앞 실행이 끝나야 다음 실행이 시작되므로 겹쳐 돌지 않습니다 |

`BookingConfirmed`·`BookingCanceled` payload에는 알림 문구용 선택 필드 세 개가 붙습니다. 키는 항상 있고, 값이 없으면 `null`입니다(K-19). `schemaVersion`은 1 그대로입니다. (BK-44)

| 필드 | 값 |
| --- | --- |
| `templeUuid` | 예약의 사찰 UUID |
| `programTitle` | 예약할 때 저장한 프로그램 이름 |
| `startDate` | 체험일(`scheduleInventory.startDate`, 한국 날짜 `yyyy-MM-dd`). 회차 재고가 없으면 `null`이고 이벤트는 그대로 기록합니다 |

`BookingConfirmed` payload: `bookingUuid`, `paymentUuid`, `userUuid`, `templeUuid`, `programTitle`, `startDate`.

### 자동 이용완료 (BookingCompleted)

하루 한 번 배치가 회차 종료일 다음 날 0시(한국 시간)부터 48시간이 지난 `CONFIRMED` 예약을 `COMPLETED`로 바꿉니다. 종료일은 `scheduleInventory.endDate`(한국 날짜)이고, 없으면 시작일(`startDate`)입니다. 정확히 48시간이 된 예약부터 대상이라, 매일 00:10 배치에서는 종료일 3일 뒤에 처리됩니다(예: 12월 6일 종료 → 12월 9일 00:10). 예약마다 따로 트랜잭션을 열어 행을 잠그고, 아직 `CONFIRMED`일 때만 상태 이력(`SYSTEM`)과 `BookingCompleted` 아웃박스 이벤트를 함께 저장합니다. 서버가 여러 대이거나 다시 돌려도 예약 하나는 한 번만 완료됩니다. 한 건이 실패하면 그 예약만 롤백되고 다음 실행에 다시 처리합니다. (BK-43, 발행 이벤트 3)

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `BOOKING_AUTO_COMPLETE_ENABLED` | `true` | `false`면 배치를 만들지 않습니다 |
| `BOOKING_AUTO_COMPLETE_CRON` | `0 10 0 * * *` | 실행 시각. 한국 시간 기준 cron(기본 매일 00:10) |

### 결제 기한 만료 자동 취소 (BookingCanceled, BK-42)

1분마다(앞 실행이 끝난 뒤부터) 배치가 결제 기한(`expiresAt`, UTC)이 지난 `PENDING_PAYMENT` 예약을 (기한, id)순으로 100건씩 읽습니다. 다음 묶음은 앞 묶음의 마지막 (기한, id) 뒤부터 이어 읽어 같은 실행에서 같은 예약을 두 번 보지 않고, 건너뛴 예약이 많아도 뒤쪽 예약까지 봅니다. 한 실행에서 최대 1,000건을 보고, 남으면 다음 실행에서 처음부터 다시 봅니다. 기한 시각부터 대상입니다.

1. 예약마다 결제 내부 API `GET /internal/payments?bookingUuid=`(PAY-10)로 결제 상태를 묻습니다. 예약과 결제를 다른 서비스로 보고 HTTP로만 묻습니다(BP-3). 잠금을 잡기 전에 묻습니다.
2. `VALID_SUCCESS`(성공 결제 있음)면 기한이 얼마나 지났든 취소하지 않습니다. 결제 성공 이벤트로 확정되거나, 기한 뒤 승인이면 그 처리(BK-41)에서 만료됩니다.
3. `IN_PROGRESS`(승인 중·결과 불명·입금 대기)이거나 호출 실패·타임아웃(연결 2초, 응답 3초)·모르는 값이면 기한 + 30분(`BOOKING_EXPIRY_UNCERTAIN_GRACE`) 전까지는 건너뛰고 다음 실행에 다시 묻습니다. 그 시각이 지나면 취소합니다. 이후 결제 성공이 밝혀지면 늦은 결제(BK-41 NOT_PAYABLE → LATE 환불)로 처리됩니다.
4. `NONE`이거나 3번의 유예가 지났으면 예약마다 따로 트랜잭션을 열어 행을 잠그고, 아직 기한이 지난 `PENDING_PAYMENT`일 때만 `CANCELED`로 바꿉니다. 좌석 반환(`reservedCount` − 인원), 상태 이력(`SYSTEM`, "결제 기한 만료"), `BookingCanceled` 아웃박스 이벤트를 함께 저장하고, 커밋 뒤 Redis 남은 좌석에도 돌려줍니다. 늦은 승인 만료(BK-41)와 같은 코드를 씁니다.
5. 그사이 확정·취소됐으면 아무것도 하지 않습니다. 한 건이 실패하면 그 예약만 롤백되고 다음 실행에 다시 봅니다.

`BookingCanceled` payload: `bookingUuid`, `userUuid`, `cancelType`(`EXPIRED`), `paymentUuid`(null), `refundAmount`(0), `refundRate`(0), `cancelRequestKey`(null), `templeUuid`, `programTitle`, `startDate`. 결제는 이 이벤트로 결제 대상을 닫고 남은 `READY` 거래를 만료합니다.

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `BOOKING_EXPIRY_ENABLED` | `true` | `false`면 배치를 만들지 않습니다. 테스트(`./gradlew test`)에서는 끕니다 |
| `BOOKING_EXPIRY_FIXED_DELAY` | `PT1M` | 실행 간격(ISO-8601). 앞 실행이 끝난 뒤부터 잽니다 |
| `BOOKING_EXPIRY_UNCERTAIN_GRACE` | `PT30M` | 결제 진행 중이거나 결제 상태를 확인할 수 없어도 기한 + 이 시간이 지나면 취소합니다 |
| `PAYMENT_SERVICE_URL` | local: `http://localhost:${server.port}`, 그 외: 없음 | 결제 내부 API 주소. 비우면 Eureka에서 `booking-payment-service`를 찾습니다. `/internal` 호출이라 인증 헤더를 붙이지 않습니다(팀 결정 34) |

### 이용자 예약 취소 (BookingCanceled, BK-13)

`POST /api/v1/bookings/{bookingUuid}/cancel` (일반 회원만, 운영자·관리자는 403). 요청 본문은 `{"cancelReason": "일정 변경"}`이고 사유는 필수, 255자 이하(`bookingStatusHistories.changeReason`)입니다. 어기면 400 `VALIDATION_FAILED`와 `error.details`.

1. 트랜잭션 안에서 예약 행을 잠가 읽습니다. 없거나 남의 예약이면 존재 여부를 숨기려고 같은 404 `BOOKING_NOT_FOUND`(예약 결과·상세 조회와 같은 규칙).
2. 환불률을 정합니다. `CONFIRMED`면 예약 때 저장한 환불 규정(`refundPolicySnapshot`)에서 체험일(`scheduleInventory.startDate`)까지 남은 일수(오늘 한국 날짜 기준)에 맞는 구간을 고릅니다. 구간을 고르는 규칙은 예약 상세(BK-11)의 환불 안내와 같습니다. 환불 불가 기간(당일·체험 시작 후 포함)이면 0입니다. `PENDING_PAYMENT`는 결제가 없으므로 0입니다.
3. 환불 금액 = 예약 금액(`totalPrice`, 확정 결제 금액과 같음) × 환불률 / 100. 원 미만은 버립니다(결제 금액보다 많이 돌려주지 않게).
4. `PENDING_PAYMENT`·`CONFIRMED`일 때만 `CANCELED`로 바꿉니다. 아니면(이미 취소, 이용완료, 노쇼) 409 `BOOKING_NOT_CANCELABLE`. 좌석 반환(`reservedCount` − 인원), 상태 이력(`USER`, `updateBy`=사용자 UUID, 사유), `BookingCanceled` 아웃박스 이벤트를 한 트랜잭션에 저장하고, 커밋 뒤 Redis 남은 좌석에도 돌려줍니다. 기한 만료(BK-42)와 같은 취소 코드(`BookingCanceler`)를 씁니다.
5. 응답: `bookingUuid`, `status`(`CANCELED`), `refundRate`, `refundAmount`. 실제 환불·가상계좌 정리는 결제가 이벤트를 받아 처리합니다(K-20).

같은 요청이 다시 오면(더블 클릭) 이미 `CANCELED`라 409 `BOOKING_NOT_CANCELABLE`이고 좌석·이력·이벤트는 한 번만 남습니다. 예약 하나는 한 번만 취소되므로 `Idempotency-Key` 헤더는 받지 않습니다. 화면은 409를 받으면 예약 상세를 다시 읽어 취소 결과를 보여 주면 됩니다.

`BookingCanceled` payload (이용자 취소)

| 필드 | 결제대기 취소 | 확정 취소 |
| --- | --- | --- |
| `bookingUuid`, `userUuid` | 예약 값 | 예약 값 |
| `cancelType` | `USER` | `USER` |
| `paymentUuid` | null | 확정 결제(`confirmedPaymentUuid`) |
| `refundAmount` | 0 | 위 3번 값(0 이상) |
| `refundRate` | 0 | 위 2번 값(0~100, null 아님) |
| `cancelRequestKey` | null | 환불이 있으면 `CANCEL:{bookingUuid}`, 0원이면 null |
| `templeUuid`, `programTitle`, `startDate` | 예약·회차 값 | 예약·회차 값 |

결제는 `refundAmount > 0`일 때만 `USER_CANCEL` 환불을 접수하고 `cancelRequestKey`(UNIQUE)로 같은 환불을 한 번만 받습니다. 결제대기 중 취소했는데 승인 중이던 결제가 나중에 성공하면 결제 확정 처리(BK-41)에서 `NOT_PAYABLE`로 전액 환불됩니다.

### 사찰 측 예약 취소 (BookingCanceled, BK-25)

`POST /api/v1/bookings/{bookingUuid}/operator-cancel` (운영자 계정만, 일반 회원·관리자는 403). 이용자 취소(`/cancel`, 일반 회원만)와 경로를 나눴습니다. 같은 경로·메서드는 컨트롤러 둘에 매핑할 수 없고, 계정 유형별 컨트롤러를 나누는 기존 구조(`/complete`)를 따릅니다. 요청 본문과 검증은 이용자 취소와 같습니다(`{"cancelReason": "..."}`, 필수, 255자 이하, 어기면 400 `VALIDATION_FAILED`와 `error.details`).

1. 예약을 UUID로 읽습니다. 없으면 404 `BOOKING_NOT_FOUND`.
2. Member `POST /internal/operator-authorizations/check`에 운영자 UUID, 예약의 사찰 UUID, `bookingCancel`을 보내 권한을 묻습니다(MEM-INT-07). 이용완료와 같이 트랜잭션 밖에서 묻습니다. 다른 사찰 소속이거나 권한이 꺼져 있으면 403 `BOOKING_ACCESS_DENIED`, Member 장애는 503 `OPERATOR_PERMISSION_UNAVAILABLE`.
3. 트랜잭션 안에서 예약 행을 잠가 다시 읽고 `PENDING_PAYMENT`·`CONFIRMED`일 때만 `CANCELED`로 바꿉니다. 아니면 409 `BOOKING_NOT_CANCELABLE`. 회차 시작 뒤에도 취소할 수 있습니다(BK-25에 기간 제한이 없음). 좌석 반환, 상태 이력(`OPERATOR`, `updateBy`=운영자 UUID, 사유), `BookingCanceled` 아웃박스 이벤트를 한 트랜잭션에 저장합니다(`BookingCanceler`).
4. 응답: `bookingUuid`, `status`(`CANCELED`), `refundRate`, `refundAmount`.

`BookingCanceled` payload (사찰 취소, 전액 환불)

| 필드 | 결제대기 취소 | 확정 취소 |
| --- | --- | --- |
| `cancelType` | `OPERATOR` | `OPERATOR` |
| `paymentUuid` | null | 확정 결제(`confirmedPaymentUuid`) |
| `refundAmount` | 0 | 예약 금액(`totalPrice`) |
| `refundRate` | 0 | 100 |
| `cancelRequestKey` | null | `CANCEL:{bookingUuid}` |
| `templeUuid`, `programTitle`, `startDate` | 예약·회차 값 | 예약·회차 값 |

결제는 `refundAmount > 0`일 때 `OPERATOR_CANCEL` 환불을 접수합니다.

### 운영자 이용완료 (BK-27)

`POST /api/v1/bookings/{bookingUuid}/complete` (운영자 계정만). 요청 본문은 없습니다.

1. 예약을 UUID로 읽습니다. 없으면 404 `BOOKING_NOT_FOUND`.
2. Member `POST /internal/operator-authorizations/check`에 운영자 UUID, 예약의 사찰 UUID, `bookingAttendance`를 보내 권한을 묻습니다(MEM-INT-07). 다른 사찰 소속이거나 권한이 꺼져 있으면 403 `BOOKING_ACCESS_DENIED`. Member가 응답하지 않으면 허용하지 않고 503 `OPERATOR_PERMISSION_UNAVAILABLE`.
3. 오늘(한국 날짜)이 회차 종료일보다 이전이면 409 `SCHEDULE_NOT_ENDED`. 종료일은 `scheduleInventory.endDate`(한국 날짜)이고, 없으면 시작일(`startDate`)입니다. 종료일 당일부터 처리합니다.
4. 트랜잭션 안에서 예약 행을 잠그고 `CONFIRMED`일 때만 `COMPLETED`로 바꿉니다. 아니면 409 `BOOKING_NOT_CONFIRMED`. 상태 이력(`OPERATOR`, `updateBy`=운영자 UUID)과 `BookingCompleted` 아웃박스 이벤트를 자동 이용완료와 같은 방법으로 함께 저장합니다.

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `MEMBER_SERVICE_URL` | local: `http://localhost:8082`, 그 외: 없음 | Member 주소. 비우면 Eureka에서 `member-service`를 찾습니다. `/internal` 호출이라 인증 헤더를 붙이지 않습니다(팀 결정 34) |

이벤트 계약 (자동·운영자 이용완료 공통, 받는 곳: Community `reviewEligibilities`, Passport)

- 토픽 `BOOKING_LIFECYCLE_TOPIC`(기본 `nirvana.booking.booking-lifecycle`), 메시지 키 = 예약 UUID
- 봉투: `eventId`, `eventType`(`BookingCompleted`), `schemaVersion`(1), `occurredAt`, `producer`(`booking-payment-service`), `traceparent`(null), `payload`
- 같은 이벤트가 두 번 올 수 있으므로 받는 쪽은 `eventId`로 중복을 거릅니다.

| payload 필드 | JSON 타입 | 설명 |
| --- | --- | --- |
| `bookingUuid` | string (UUID) | 예약 UUID |
| `userUuid` | string (UUID) | 예약한 사용자 UUID |
| `templeUuid` | string (UUID) | 사찰 UUID |
| `templeName` | string | 완료 시점의 사찰 이름(`templeGates.templeName`) |
| `programUuid` | string (UUID) | 프로그램 UUID |
| `programTitle` | string | 예약할 때 저장한 프로그램 이름 |
| `scheduleUuid` | string (UUID) | 회차 UUID |
| `completedAt` | string | 이용완료 시각, UTC ISO 8601 초 단위(예: `2026-12-08T15:10:00Z`) |

### 운영자 노쇼 처리 (BK-28)

`POST /api/v1/bookings/{bookingUuid}/no-show` (운영자 계정만). 요청 본문은 없습니다.

1. 예약을 UUID로 읽습니다. 없으면 404 `BOOKING_NOT_FOUND`.
2. 운영자 이용완료와 같은 방법으로 Member에 `bookingAttendance` 권한을 묻습니다. 없으면 403 `BOOKING_ACCESS_DENIED`, Member가 응답하지 않으면 503 `OPERATOR_PERMISSION_UNAVAILABLE`.
3. 오늘(한국 날짜)이 회차 시작일(`scheduleInventory.startDate`)보다 이전이면 409 `SCHEDULE_NOT_STARTED`. 시작일 당일부터 처리합니다.
4. 트랜잭션 안에서 예약 행을 잠그고 `CONFIRMED`일 때만 `NOSHOW`로 바꿉니다. 아니면 409 `BOOKING_NOT_CONFIRMED`. 상태 이력(`OPERATOR`, `updateBy`=운영자 UUID, 사유 "운영자 노쇼 처리")을 저장합니다.

좌석 반환, 환불, 이벤트 발행은 하지 않습니다. 노쇼가 된 예약은 자동 이용완료 대상이 아니므로 `BookingCompleted`가 나가지 않습니다. 노쇼 이벤트는 알림 서비스와 합의한 뒤 추가합니다.

### 운영자 예약 목록·상세·연락처 보기 (BK-21, BK-22, BK-23)

운영자 계정만 부를 수 있습니다(일반 회원·관리자는 403 `FORBIDDEN`). 권한은 Member `POST /internal/operator-authorizations/check`에 `bookingRead`를 보내 묻습니다(MEM-INT-07). 목록은 요청한 `templeUuid`, 상세·연락처는 예약의 사찰로 묻고, 트랜잭션 밖에서 부릅니다. 다른 사찰이거나 권한이 꺼져 있으면 403 `BOOKING_ACCESS_DENIED`, Member 장애는 503 `OPERATOR_PERMISSION_UNAVAILABLE`입니다.

| API | 설명 |
| --- | --- |
| `GET /api/v1/bookings?templeUuid=` | 사찰 예약 목록. `status=CANCELED`면 취소 내역(BK-23) |
| `GET /api/v1/bookings/{bookingUuid}/operator-detail` | 예약 상세. 이용자 상세(`/detail`)와 경로를 나눴습니다 |
| `GET /api/v1/bookings/{bookingUuid}/contact` | 예약자 연락처 '보기'. 이름·전화·이메일 전체 |

목록 쿼리 파라미터

| 쿼리 파라미터 | 설명 |
| --- | --- |
| `templeUuid` | 필수. 화면에서 고른 사찰 |
| `programTitle` | 예약 당시 프로그램명 부분 일치. 최대 150자 |
| `bookingNumber` | 예약번호 부분 일치. 최대 30자 |
| `contactName` | 예약자 이름 부분 일치. 최대 50자 |
| `startDateFrom`, `startDateTo` | 체험 시작일(한국 날짜 `yyyy-MM-dd`) 범위, 양 끝 포함. 하나만 줘도 됩니다. 종료일이 시작일보다 앞이면 400 |
| `status` | `PENDING_PAYMENT`, `CONFIRMED`, `COMPLETED`, `CANCELED`, `NOSHOW` 중 하나 |
| `page`, `size` | 관리자 목록과 같습니다. page는 0부터, size 기본 20·최대 100, 벗어나면 400 |

- 글자 조건 정리·`%`·`_` 처리·정렬(최신 신청순)은 관리자 목록(BK-31)과 같습니다. 필수 값이 없거나 형식·길이가 틀리면 400 `VALIDATION_FAILED`와 `error.details`.
- 항목: `bookingUuid`, `bookingNumber`, `templeName`, `contactName`(가림), `programTitle`, `startDate`, `status`, `cancelByType`, `cancelReason`. 취소 주체(`USER`·`OPERATOR`·`SYSTEM`)와 사유는 취소된 예약에만 있고 아니면 `null`입니다. 시스템 취소는 결제 기한 만료뿐이라 사유를 `기한 만료`로 줍니다.
- 쿼리는 `IX_bookings_temple_status`를 탑니다. 정렬은 filesort입니다. 사찰명·체험 날짜·취소 이력은 한 페이지 분을 묶어 읽습니다(요청 한 번에 최대 5번).

상세 응답: `bookingUuid`, `bookingNumber`, `programTitle`, `startDate`, `endDate`(회차 종료일, 없으면 `null`), `adultCount`, `youthCount`, `totalPrice`, `status`, `contact`(`name`·`phone`·`email` 가림), `requestNote`, `participants`(`representative`, `name` 가림, `age`, `type`, `gender`), `statusHistories`(`status`, `createdAt`, `updateByType`, `changeReason`), `payment`.

- `payment`(`paymentUuid`, `method`, `amount`, `status`, `depositDueAt`)는 Member에 `paymentRead`도 물어 켜져 있을 때만 줍니다. 꺼져 있거나 Member가 응답하지 않으면 결제 정보만 빼고(`null`) 상세는 200으로 줍니다. 결제 거래가 아직 없어도 `null`입니다.
- 결제 정보는 결제 모듈의 기존 조회를 내부 메서드로 불러 만듭니다. 확정 결제가 있으면 그 결제, 없으면 가장 최근 결제 시도입니다. `depositDueAt`(UTC)은 입금 대기 중인 가상계좌에만 있습니다.

가림 규칙: 이름은 첫 글자와 마지막 글자만(`홍길동` → `홍*동`, 두 글자면 `홍*`), 전화는 앞 3자리와 뒤 4자리만(`010****5678`), 이메일은 아이디 앞 2자와 도메인만(`ho**@example.com`). 예약 없음은 404 `BOOKING_NOT_FOUND`이고 권한보다 먼저 확인합니다.

### 운영자 회차별 참가자 명단 (BK-24)

`GET /api/v1/bookings/schedules/{scheduleUuid}/participants` (운영자 계정만, 조회만). 사용자·관리자 계정은 403 `FORBIDDEN`, UUID 형식이 틀리면 400 `INVALID_REQUEST`입니다.

1. 회차 재고 사본(`scheduleInventory`)을 회차 UUID로 읽습니다. 없으면 404 `SCHEDULE_NOT_FOUND`.
2. 회차의 사찰 UUID로 Member에 `bookingRead` 권한을 묻습니다(MEM-INT-07, 트랜잭션 밖). 다른 사찰 소속이거나 권한이 꺼져 있으면 403 `BOOKING_ACCESS_DENIED`, Member가 응답하지 않으면 503 `OPERATOR_PERMISSION_UNAVAILABLE`.
3. 그 회차의 `CONFIRMED` 예약과 참가자를 읽어 명단을 만듭니다. 페이지 없이 한 번에 줍니다(회차 정원 범위).

- 정렬: 예약 신청 순(`createdAt`, 같으면 `id`) → 대표 참가자 먼저 → 참가자 입력 순(`id`).
- `summary`: `scheduleUuid`, `startDate`·`endDate`(한국 날짜), `programName`(프로그램 사본의 현재 이름, 없으면 `null`), `confirmedBookingCount`, `participantCount`, `adultCount`, `youthCount`, `maleCount`, `femaleCount`, `genderUnknownCount`(성별을 넣지 않은 참가자).
- `participants[]`: `bookingNumber`, `representative`, `name`, `age`, `type`(`ADULT`/`YOUTH`), `gender`, `phone`, `countryCode`. 현장 운영용이라 이름·연락처를 마스킹하지 않습니다. `phone`은 참가자가 입력한 값이고 없으면 `null`이며, 예약자 연락처로 채우지 않습니다.
- 쿼리는 요청 한 번에 4번입니다(회차 재고, 프로그램 사본, 확정 예약 `IX_bookings_schedule_status`, 참가자 `IX_bookingParticipants_bookingId`의 IN 조회).

### 관리자 전체 예약 조회 (BK-31)

`GET /api/v1/admin/bookings` (관리자 계정만, 조회만). 사용자·운영자 계정은 403 `FORBIDDEN`입니다.

| 쿼리 파라미터 | 설명 |
| --- | --- |
| `bookingNumber` | 예약번호 부분 일치. 최대 30자 |
| `templeName` | 사찰명 부분 일치. `templeGates.templeName` 기준이라 사찰 사본이 없는 예약은 걸리지 않습니다. 최대 100자 |
| `contactName` | 예약자 이름 부분 일치. 최대 50자 |
| `status` | `PENDING_PAYMENT`, `CONFIRMED`, `COMPLETED`, `CANCELED`, `NOSHOW` 중 하나. 다른 값은 400 `VALIDATION_FAILED` |
| `page`, `size` | page는 0부터, size 기본 20·최대 100. 범위를 벗어나면 400 `VALIDATION_FAILED`(다른 목록 API처럼 100으로 줄이지 않습니다) |

- 모두 선택입니다. 글자 조건은 앞뒤 공백을 지우고, 비어 있으면 조건 없음입니다. `%`·`_`는 글자 그대로 찾습니다. 대소문자는 DB 정렬 규칙(`utf8mb4_0900_ai_ci`)을 따라 구분하지 않습니다.
- 정렬은 최신 신청순(`createdAt` 내림차순, 같으면 `id` 내림차순) 고정입니다.
- 응답은 `PageResponse`이고 항목은 `bookingUuid`, `bookingNumber`, `templeName`, `contactName`, `programTitle`, `startDate`(체험 날짜, 한국 날짜 `yyyy-MM-dd`), `status`입니다. 예약자 이름은 마스킹하지 않습니다.
- 사찰명은 `templeGates`, 체험 날짜는 `scheduleInventory.startDate`에서 한 페이지 분을 묶어 읽습니다. 사본이 없으면 `null`입니다.
- 요청 한 번에 쿼리는 최대 4번입니다(목록, 개수, 사찰 사본, 회차 재고). `status`만 주면 `IX_bookings_status_expiresAt`을 타고, 부분 일치 조건은 인덱스를 타지 않습니다.

### 결제·환불 이벤트

- 결제는 `BOOKING_LIFECYCLE_TOPIC`에서 예약 신청·취소·확정 실패를 수신합니다. 새 결제 성공 이벤트는 별도 설정 없이 항상 봉투 v1(K-01)로 `nirvana.payment.payment-succeeded`에 발행합니다. 기존 outbox에 남은 평면 메시지는 `payment.events`로 발행하며 예약은 전환 기간 동안 두 토픽을 모두 읽습니다.
- 두 스키마에는 팀 DDL의 `outboxEvents`, `processedEvents`가 필요합니다. 결제 스키마에는 `paymentTargets`와 `APPROVING`을 허용하는 결제 거래 상태 정의가 필요합니다.
- `BOOKING_PAYMENT_EVENTS_ENABLED=false`는 결제 이벤트 발행과 예약·결제 간 이벤트 수신을 끕니다.

### 가상계좌 발급

- 결제 준비에서 `VIRTUAL_ACCOUNT`를 선택한 뒤, 프론트는 준비 응답의 `paymentExpiresAt`을 토스 결제창의 `virtualAccount.dueDate`로 넘깁니다. 결제창에서 돌아온 값은 기존 `POST /api/v1/payments/{paymentUuid}/confirm`에 보냅니다.
- 토스 발급 결과와 예약 입금 기한이 일치하면 `WAITING_DEPOSIT`, 계좌 정보, Outbox 이벤트를 같은 트랜잭션에서 기록합니다. 예약 소유자는 승인 응답과 결제 상세에서 계좌 정보를 확인할 수 있습니다.
- Outbox는 `VirtualAccountIssued`를 `nirvana.payment.virtual-account-issued`에 발행합니다. 메시지 키는 예약 UUID이며 본문에는 사용자·예약·결제 UUID, 금액, 입금 기한만 담습니다. 토픽 자동 생성이 꺼진 환경에서는 토픽을 미리 생성합니다.
- 가상계좌를 사용하는 결제 스키마에는 `virtualAccounts.secret`과 `depositorName VARCHAR(100) NOT NULL`이 필요합니다. 가상계좌 발급 테스트 환경에는 `PAYMENT_VIRTUAL_ACCOUNT_ENABLED=true`, `PAYMENT_ENCRYPTION_KEY`(Base64로 인코딩한 32바이트 키), 토스 테스트 시크릿을 설정합니다. 입금 웹훅과 미입금 취소 흐름을 연결하기 전까지 기본값은 `false`입니다.

### 입금 기한과 카드 환불 알림

- 결제 스키마에는 `virtualAccounts.depositDueNotifiedAt DATETIME NULL`이 필요합니다. 1분마다 입금 대기 거래를 검사하고, 기한이 지나지 않았으며 30분 이내인 거래에 `VirtualAccountDepositDueSoon`을 한 번 기록합니다. 거래의 알림 처리 시각과 Outbox는 함께 커밋합니다.
- 카드 취소 실행 또는 PG 재조회가 환불 성공을 확인하면 `RefundSucceeded`를 기록합니다. 토스가 요청 오류로 취소를 확정 거절하면 `RefundFailed`를 기록하고, 결과 불명이면 `UNKNOWN`으로 남겨 재조회합니다.
- 토픽은 각각 `nirvana.payment.virtual-account-deposit-due-soon`, `nirvana.payment.refund-succeeded`, `nirvana.payment.refund-failed`이며 키는 예약 UUID입니다. 환불 payload에 계좌 정보와 PG 오류 코드는 포함하지 않습니다.

### 가상계좌 환불 계좌

- 결제 스키마의 `refundDetails`에는 `pgAttemptNo INT NOT NULL DEFAULT 0`이 필요하고, `accountNumber VARCHAR(255)`·`holderName VARCHAR(60)`은 NULL을 허용해야 합니다. 입금 완료된 가상계좌의 환불은 `WAITING_ACCOUNT`로 기록하고, 같은 트랜잭션에서 `RefundAccountRequested`를 Outbox에 저장합니다.
- 예약 소유자가 `PUT /api/v1/payments/{paymentUuid}/refunds/{refundUuid}/account`로 은행 코드, 계좌번호, 예금주를 입력하면 환불이 `REQUESTED`로 바뀝니다. 계좌번호는 `PAYMENT_ENCRYPTION_KEY`로 암호화하며 API 응답·Kafka에는 계좌 정보를 포함하지 않습니다.
- 토스가 계좌 오류를 확정하면 `WAITING_ACCOUNT`로 되돌리고 계좌 입력 이벤트를 재발행합니다. 수정된 계좌 제출 시에만 다음 PG 멱등 키를 사용합니다. 응답을 못 받은 경우 기존 키를 보존하고 토스 조회에서 기존 환불을 찾습니다.
- `nirvana.payment.refund-account-requested` 토픽의 레코드 키는 예약 UUID입니다. 이 이벤트의 소비와 계좌번호 보관 기한 만료 처리는 후속 작업입니다.
  예약 outbox 발행기는 `OUTBOX_DISPATCH_ENABLED`로 제어합니다.
- 카드 환불 실행과 재확인 작업은 `payment.refund.worker.enabled=true`로 활성화합니다. aws 프로필은 기본으로 켜고 `PAYMENT_REFUND_WORKER_ENABLED=false`로 끕니다. local 기본값은 꺼짐입니다.

### 토스 승인 복구

- 승인 결과 불명(`UNKNOWN`)과 2분 넘게 멈춘 `APPROVING` 결제를 1분마다 토스 조회로 확정합니다. `payment.approval-recovery.enabled`(환경변수 `PAYMENT_APPROVAL_RECOVERY_ENABLED`)로 제어하며 aws 프로필은 기본으로 켜고 local 기본값은 꺼짐입니다.
- 토스 조회가 승인 후 취소·부분 취소·금액 불일치·가상계좌 발급 미확인이면 거래에 `needsReview`와 `reviewReason`을 남기고 자동 복구 대상에서 제외합니다. 관리자는 `GET /api/v1/admin/payments?needsReview=true`로 검토 대상을 찾습니다.
- 예약이 확정을 거절해 `DUP:{paymentUuid}`·`LATE:{paymentUuid}` 환불이 접수된 결제는 결제 상태 내부 API에서 유효한 성공으로 보지 않습니다. 그래서 결제대기 예약은 기한이 지나면 만료 배치가 취소합니다.

### Kafka 토픽·컨슈머 그룹·DLT

팀 규칙상 브로커의 토픽 자동 생성은 끄므로(K-10) 아래 토픽을 미리 만들어 둡니다. 파티션 3개, 복제 수는 로컬 1·공용 서버 3, 보존 7일(DLT 14일). 생성 주체(인프라 스크립트 또는 서비스)는 팀에서 정하는 중입니다.

| 토픽 | 발행 | 수신 (컨슈머 그룹) |
| --- | --- | --- |
| `nirvana.booking.booking-lifecycle` | 예약 | 결제 (`payment-booking-lifecycle`) |
| `nirvana.payment.payment-succeeded` | 결제 (봉투 v1) | 예약 (`booking-payment-confirmation`) |
| `payment.events` (전환 기간만) | 결제 (옛 평면 형식) | 예약 (`booking-payment-confirmation`) |
| `nirvana.program.schedule-lifecycle` | Program | 예약 (`booking-schedule-inventory`) |
| `nirvana.program.program-upserted` | Program | 예약 (`booking-program-reference`) |
| `nirvana.temple.temple-upserted` | Temple | 예약 (`booking-temple-gate`) |
| `nirvana.temple.cancellation-policy-activated` (임시) | Temple | 예약 (`booking-refund-policy`) |
| `nirvana.dlt.payment-booking-lifecycle` | 결제 수신 실패 | 담당자 확인 |
| `nirvana.dlt.booking-payment-confirmation` | 예약 수신 실패 | 담당자 확인 |
| `nirvana.dlt.booking-schedule-inventory` | 회차 이벤트 수신 실패 | 담당자 확인 |
| `nirvana.dlt.booking-program-reference` | 프로그램 사본 수신 실패 | 담당자 확인 |
| `nirvana.dlt.booking-temple-gate` | 사찰 사본 수신 실패 | 담당자 확인 |
| `nirvana.dlt.booking-refund-policy` | 환불 규정 사본 수신 실패 | 담당자 확인 |

- 소비 실패(K-15·16): 형식 오류(JSON 아님, 필수 필드 누락, 키와 payload 불일치, 모르는 schemaVersion)와 환불 접수 거절은 재시도 없이 DLT로 보냅니다. 그 밖의 오류는 1초부터 2배씩, 최대 60초 간격으로 누적 10분 재시도한 뒤 DLT로 보냅니다. DLT 이름은 `nirvana.dlt.{컨슈머 그룹}`, 파티션은 원본과 같습니다.
- 원인을 해결한 뒤 DLT 메시지를 원본 토픽에 다시 보내면 됩니다. eventId가 같으므로 중복 처리에 안전합니다.
- 그룹 이름은 `booking-payment.events.booking-group`, `booking-payment.events.payment-group`(환경변수 `BOOKING_PAYMENT_EVENTS_BOOKING_GROUP`, `BOOKING_PAYMENT_EVENTS_PAYMENT_GROUP`)로 바꿀 수 있습니다.
  회차·프로그램·사찰 그룹은 `booking-payment.events.schedule-inventory-group`, `program-reference-group`, `temple-gate-group`으로, 토픽은 `booking-payment.events.topics.schedule-lifecycle`, `program-upserted`, `temple-upserted`로 바꿀 수 있습니다.
  환불 규정 그룹은 `booking-payment.events.refund-policy-group`, 토픽은 `booking-payment.events.topics.refund-policy`로 바꿀 수 있습니다.

결제 성공 토픽 전환 순서(통합본 §8, 소비자 먼저):

1. 이 서비스의 예약 수신 변경을 배포한다. 예약이 `payment.events`(평면)와 `nirvana.payment.payment-succeeded`(봉투 v1)를 둘 다 읽는다. 같은 eventId가 두 토픽으로 와도 `processedEvents`로 한 번만 처리한다.
2. 봉투 v1 고정 발행 버전을 배포한다. 전환용 환경변수는 필요하지 않다.
3. `payment.events`의 `booking-payment-confirmation` lag이 0이고 결제 outbox에 옛 형식 `PENDING`이 0인지 확인한 뒤 옛 토픽 구독을 없앤다(후속 작업). 그 전까지는 `booking-payment.events.topics.payment-succeeded-legacy`를 빈 값으로 두면 옛 토픽 구독만 끌 수 있다.

로컬 토픽 생성 예시(`apache/kafka` 이미지, 복제 수는 브로커 수에 맞춥니다):

```bash
for topic in nirvana.booking.booking-lifecycle nirvana.payment.payment-succeeded \
  nirvana.program.schedule-lifecycle nirvana.program.program-upserted nirvana.temple.temple-upserted \
  nirvana.dlt.payment-booking-lifecycle nirvana.dlt.booking-payment-confirmation \
  nirvana.dlt.booking-schedule-inventory nirvana.dlt.booking-program-reference nirvana.dlt.booking-temple-gate \
  nirvana.temple.cancellation-policy-activated nirvana.dlt.booking-refund-policy; do
  docker exec msa-kafka-1 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
    --create --if-not-exists --topic "$topic" --partitions 3 --replication-factor 1
done
```

### 회차·프로그램·사찰 이벤트 수신 (BK-48)

모두 봉투 형식(K-01)이고 레코드 키는 대상 UUID입니다. 키와 payload의 UUID가 다르거나 필수 필드가 없으면 형식 오류로 바로 DLT에 갑니다. 처리한 eventId는 업무 변경과 같은 트랜잭션에서 `processedEvents`에 기록해 한 번만 반영합니다(K-14).

| eventType | 반영 |
| --- | --- |
| `ScheduleCreated` | `scheduleInventory` 행이 없을 때만 만듭니다(예약 좌석 0). 이미 있으면 그대로 둡니다. `endDate`(한국 날짜, 선택, Program `operationEndDate`)는 회차 종료일로 저장합니다 |
| `ScheduleCapacityChanged` | 정원 = max(저장값, 받은 값). `version` 낙관적 잠금으로 저장하고, 그사이 예약 좌석 변경과 충돌하면 롤백 후 재시도합니다. 늘었으면 커밋 뒤 Redis 남은 좌석 키를 지웁니다. 재고 행이 아직 없으면 일시 오류로 재시도하고, 10분 뒤 DLT로 갑니다(생성 뒤 DLT에서 다시 보냅니다) |
| `ScheduleSaleStatusChanged`, 그 밖 | 무시합니다(`bookable`·`saleVersion` 미사용, D-16) |
| `ProgramUpserted` | `programReferences`를 없으면 만들고, 받은 `sourceVersion`이 저장값보다 클 때만 덮어씁니다(K-17). `updatedAt`은 봉투 `occurredAt`. `category`는 `TEMPLE_STAY`·`TEMPLE_FOOD`·`MINDFULNESS`·`SEON_MUDO`·`OTHER`이고, 전환 기간에는 옛 값(`OVERNIGHT`·`DAY` → `TEMPLE_STAY`, `REST` → `MINDFULNESS`, `EXPERIENCE` → `OTHER`)도 바꿔 저장합니다(#159) |
| `TempleUpserted` | `templeGates`를 같은 규칙으로 갱신합니다. `TempleStatusChanged`는 구독하지 않습니다(D-15) |

payload 예시(봉투의 `payload` 칸):

```json
{"scheduleUuid": "44444444-0000-0000-0000-000000000001", "programUuid": "22222222-0000-0000-0000-000000000001",
 "templeUuid": "11111111-0000-0000-0000-000000000001", "startDate": "2027-01-05", "capacity": 20,
 "bookable": true, "saleVersion": 1, "endDate": "2027-01-06"}
{"scheduleUuid": "44444444-0000-0000-0000-000000000001", "capacity": 30}
{"programUuid": "22222222-0000-0000-0000-000000000001", "templeUuid": "11111111-0000-0000-0000-000000000001",
 "templeName": "봉은사", "name": "산사의 하루", "category": "TEMPLE_STAY", "adultPrice": 30000, "youthPrice": 20000,
 "status": "ACTIVE", "adminSuspended": false, "sourceVersion": 3}
{"templeUuid": "11111111-0000-0000-0000-000000000001", "ownerOperatorUuid": "33333333-0000-0000-0000-000000000001", "name": "봉은사",
 "status": "ACTIVE", "statusChanging": false, "maxConcurrentCapacity": 40, "sourceVersion": 5}
```

이용완료(BK-27)는 `endDate` 당일 KST 0시부터, 자동 이용완료(BK-43)는 `endDate` 다음 날 KST 0시 + 48시간부터 판단합니다. `endDate`가 NULL이면 `startDate` 기준입니다.

예약 스키마에는 `scheduleInventory.endDate`가 필요합니다. local 프로필은 `ddl-auto: validate`로 스키마를 확인합니다.

### 환불 규정 변경 수신 (BK-32, 통합본 27번)

Temple이 사찰의 취소·환불 정책을 새 버전으로 바꾸면 `policyReferences`(사찰마다 한 행)를 만들거나 갱신합니다. 예약 신청은 이 사본을 읽어 `bookings.policySetUuid`·`refundPolicySnapshot`에 복사하고, 사본이 없으면 409 `BOOKING_POLICY_UNAVAILABLE`로 막습니다.

> 이벤트 이름 `CancellationPolicyActivated`와 토픽 `nirvana.temple.cancellation-policy-activated`는 통합본에 아직 없어 프로그램·사찰 develop 구현을 따른 **임시값**입니다. 확정되면 이름은 `SyncRefundPolicyUseCase.CANCELLATION_POLICY_ACTIVATED`, 토픽은 `booking-payment.events.topics.refund-policy`만 바꿉니다.

| 항목 | 값 |
| --- | --- |
| 토픽 / 컨슈머 그룹 | `nirvana.temple.cancellation-policy-activated` / `booking-refund-policy` (DLT `nirvana.dlt.booking-refund-policy`) |
| 레코드 키 | 정책 묶음 UUID(`policySetUuid`). 보내는 쪽 aggregate가 정책 묶음이라 사찰 UUID가 아닙니다 |
| payload | `templeUuid`, `policySetUuid`, `versionNo`, `rules[{deadlineDaysBefore, refundRate}]` (모두 필수, `rules` 1개 이상) |
| 반영 | 사본이 없으면 만들고, `versionNo`가 저장된 `sourceVersion`보다 클 때만 `policySetUuid`·`versionNo`·`rules`·`sourceVersion`(= `versionNo`)을 덮어씁니다. 같거나 작으면 무시합니다. `updatedAt`은 봉투 `occurredAt` |
| 중복 | 같은 eventId는 `processedEvents`로 한 번만 반영합니다(K-14) |
| 형식 오류 → 바로 DLT | 필수 칸 없음, `rules`가 배열이 아니거나 비어 있음, 구간 칸 없음, `refundRate`가 0~100 밖, `deadlineDaysBefore` 음수, 키 불일치, 모르는 schemaVersion |
| 다른 eventType | 무시하고 커밋합니다 |

`rules`는 예약 상세·이용자 취소가 읽는 형식(`[{"deadlineDaysBefore":7,"refundRate":100}, ...]`) 그대로 저장합니다.

```json
{"templeUuid": "11111111-0000-0000-0000-000000000001", "policySetUuid": "55555555-0000-0000-0000-000000000001",
 "versionNo": 2, "rules": [{"deadlineDaysBefore": 7, "refundRate": 100}, {"deadlineDaysBefore": 1, "refundRate": 50}]}
```

### Redis 좌석 선차감 (선택)

예약 신청 때 Redis에서 회차 남은 좌석을 먼저 확인·차감해, 매진 요청은 DB 잠금 없이 바로 409 `SCHEDULE_SEATS_INSUFFICIENT`로 거절합니다. 최종 기준은 DB 조건부 UPDATE입니다. (BK-07)

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `SEAT_HOLD_REDIS_ENABLED` | `false` | `true`면 좌석 선차감을 켭니다. `false`면 Redis에 접속하지 않고 DB 방식으로만 예약합니다 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | `localhost` / `6379` / 없음 | Redis 접속 정보 |
| `SEAT_HOLD_REDIS_TTL` | `PT10M` | 남은 좌석 키(`booking:seats:<scheduleUuid>`) 유지 시간. 지나면 DB 값(`capacity - reservedCount`)으로 다시 채웁니다 |
| `SEAT_HOLD_REDIS_PAUSE_AFTER_FAILURE` | `PT30S` | Redis 연결에 실패하면 이 시간 동안 Redis를 부르지 않고 DB 방식으로만 예약합니다 |

- Redis가 없거나 응답이 늦으면(200ms) 경고 로그를 남기고 DB 방식으로 예약합니다. Redis 상태는 헬스 체크에 넣지 않습니다.
- 로컬에서 켤 때는 Redis 컨테이너를 띄우고 `.env`에 `SEAT_HOLD_REDIS_ENABLED=true`, `REDIS_PORT=16380`을 넣습니다.

   ```bash
   docker run -d --name booking-redis -p 127.0.0.1:16380:6379 redis:7-alpine
   ```

- DB의 `reservedCount`를 직접 고쳤다면 Redis 키도 지웁니다: `docker exec booking-redis redis-cli del booking:seats:<scheduleUuid>`

## 요청 인증

요청은 게이트웨이를 거쳐 들어옵니다. 공통 내부 인증 필터 패키지가 헤더를 확인합니다. (AUTH-36)

| 받은 헤더 | 결과 |
| --- | --- |
| 헤더 없음(비로그인) | 통과. 로그인 필요 API는 401 `UNAUTHORIZED` |
| `X-Internal-Token` + `X-User-Id` + `X-Account-Type` | 통과. 컨트롤러는 `@LoginAccount CurrentAccount`로 받음 |
| 시크릿 없음·다름, 신원 헤더 하나만 있음·형식 틀림 | 401 `INVALID_INTERNAL_TOKEN` |
| `@RequireAccountType`과 계정 유형이 다름 | 403 `FORBIDDEN` |
| `/internal/**`에 헤더 없음(서비스 간 호출) | 통과. 헤더를 붙였는데 값이 틀리면 401 (팀 결정 34) |
| `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui/**` | 검사 안 함 |

로컬에서 직접 호출할 때는 `.env`의 `INTERNAL_TOKEN_SECRET` 값을 `X-Internal-Token`에 넣습니다.

### 메트릭 수집 (Prometheus)

- `GET /actuator/prometheus`를 서비스 포트로 노출합니다(actuator는 `health`, `prometheus`만 열림). Prometheus 수집 대상은 `<서버 주소>:<서비스 포트>`, `metrics_path: /actuator/prometheus`입니다.
- 이 경로는 내부 인증 필터를 거치지 않으므로, 서버 포트가 외부에 열려 있으면 보안 그룹으로 Prometheus 서버만 허용해야 합니다.

## 내부 API

다른 서비스가 직접 부르는 `/internal/**` API입니다. 게이트웨이 라우트에 넣지 않습니다. 공통 인증 패키지(0.1.1)는 헤더가 하나도 없으면 통과시키고, `X-Internal-Token`을 보냈는데 값이 틀리면 401 `INVALID_INTERNAL_TOKEN`으로 막습니다.

| 경로 | 호출자 | 요청 | 응답 |
| --- | --- | --- | --- |
| `GET /internal/payments?bookingUuid=` | Booking 결제 기한 만료 배치 (PAY-10) | 예약 UUID | 200 결제 상태(`VALID_SUCCESS`·`IN_PROGRESS`·`NONE`) |
| `POST /internal/v1/bookings/usage-checks` | Temple (INACTIVE·CLOSED 전환 전, BK-51·TEM-X-007), Program (판매 중지·회차 폐지·삭제·가격 변경·회차 날짜 변경 전, BK-47·PRG-X-010) | `{ "templeUuid": "UUID" }`, `{ "programUuid": "UUID" }`, `{ "scheduleUuid": "UUID" }` 중 하나 | 200 `{ "hasOngoingBookings": bool, "hasBookingHistory": bool, "ongoingBookingCount": number }` |

예약 사용 여부 확인(`usage-checks`):

- `hasOngoingBookings`: 상태가 `PENDING_PAYMENT`·`CONFIRMED`인 예약이 있음
- `ongoingBookingCount`: 그 예약 수. 회차 날짜와 상관없이 세므로 이용일이 지났는데 아직 완료·노쇼 처리가 안 된 확정 예약도 들어갑니다. 사찰 전환 불가 안내(TEM-S-011)의 "진행 중 예약 N건"에 씁니다.
- `hasBookingHistory`: 상태와 관계없이(취소·완료·노쇼 포함) 예약이 있음
- 예약·재고 행이 없으면 `false`·`false`·`0`으로 200입니다.
- 셋 다 없거나 2개 이상 보내면 400 `VALIDATION_FAILED`(`details[0].field = singleTarget`), UUID 형식이 틀리면 400 `INVALID_REQUEST`입니다.
- 확인만 합니다. 행 잠금, 판매 차단(`bookable`·`saleVersion` 변경), 예약 취소·환불, 이벤트 발행은 하지 않습니다. BK-51의 회차 목록·`saleVersion`은 받지 않습니다. 확인 직후 새 예약이 들어올 수 있으므로 사찰은 `temples.statusChanging`으로 판매를 먼저 막습니다(TEM-S-012).
- 기준별 쿼리: 진행 중 건수 `count` 1번, 건수가 0일 때만 이력 `exists` 1번(최대 2번).
  - 사찰: `bookings.templeUuid`의 `IX_bookings_temple_status`
  - 회차: `bookings.scheduleUuid`의 `IX_bookings_schedule_status`
  - 프로그램: `bookings.programUuid`의 `IX_bookings_program_status`. 이 인덱스가 없는 DB에는 `db/migrations/V004__bookings_program_status_index.sql`을 적용합니다(운영 DB는 2026-12-10 적용).

```bash
curl -X POST http://localhost:8083/internal/v1/bookings/usage-checks \
  -H 'Content-Type: application/json' \
  -d '{"templeUuid":"<templeUuid>"}'
```

## 빌드·테스트

macOS, Linux, Windows Git Bash:

```bash
./gradlew build
```

Windows PowerShell:

```powershell
.\gradlew.bat build
```

JAR만 빌드하려면 bootJar를 사용합니다.
현재 기본 CI는 develop·main 대상 PR에서 bootJar를 실행합니다.
build에 포함된 테스트 실행과 CI의 실제 검사 범위는 구분해서 확인하세요.

## 개발 규칙

개발과 기여 방법은 [CONTRIBUTING.md](CONTRIBUTING.md)를 참고하세요.

## 공통 내부 인증 패키지

Gradle과 Docker 빌드는 `com.nirvana:nirvana-internal-auth-filter:0.1.1`을 GitHub Packages에서 받습니다. Actions의 `NIRVANA_PACKAGES_USER` 변수와 `NIRVANA_PACKAGES_TOKEN` Secret을 사용합니다. 로컬 빌드에서도 같은 이름의 환경변수를 사용합니다.

실행 환경에는 Gateway와 같은 32자 이상의 `INTERNAL_TOKEN_SECRET`을 설정합니다. 서비스 간 `/internal/**` 요청에는 `X-Internal-Token`, `X-User-Id`, `X-Account-Type`을 붙이지 않습니다(팀 결정 34).
