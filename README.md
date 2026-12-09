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
   | `programReferences` | 프로그램 3개: 1번 사찰 OVERNIGHT(성인 80,000 / 청소년 50,000)·DAY(30,000 / 20,000), 2번 사찰 OVERNIGHT(70,000 / 40,000) |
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

예약 상태 이벤트는 `outboxEvents`에 예약과 같은 트랜잭션으로 저장되고, 발행기가 1초마다 Kafka로 보냅니다. 발행기는 행을 `FOR UPDATE SKIP LOCKED`로 선점하므로 서버가 여러 대여도 한 이벤트는 한 곳에서만 보냅니다. 실패하면 2^n초(최대 300초) 뒤 다시 보내고, 10번째 실패에 `FAILED`로 둡니다. Kafka에 닿지 못한 실패는 횟수에 넣지 않습니다. (BK-44, 팀 Kafka 규칙 K-11)

| 환경변수 | 기본값 | 설명 |
| --- | --- | --- |
| `KAFKA_BOOTSTRAP_SERVERS` | local: `localhost:9092,localhost:9094,localhost:9096` | Kafka 브로커 주소 |
| `BOOKING_LIFECYCLE_TOPIC` | `nirvana.booking.booking-lifecycle` | 예약 상태 이벤트 토픽. 메시지 키는 예약 UUID(`aggregateUuid`) |
| `OUTBOX_DISPATCH_ENABLED` | `true` | `false`면 발행기를 만들지 않아 Kafka에 접속하지 않습니다. 이벤트는 `PENDING`으로 쌓입니다 |

### 결제·환불 이벤트

- 결제는 `BOOKING_LIFECYCLE_TOPIC`에서 예약 신청·취소·확정 실패를 수신합니다. 결제 성공은 `payment.events`에 발행합니다.
- 두 스키마에 팀 DDL의 `outboxEvents`, `processedEvents`를 적용합니다. 기존 환경을 전환할 때는 예약 쓰기를 일시 중지하고
  `db/migrations/V001__booking_payment_targets.sql`과 `db/migrations/V002__payment_approving_status.sql`을 순서대로 적용합니다.
  마이그레이션 실행 계정에는 두 스키마의 테이블 접근 권한이 필요합니다.
- `BOOKING_PAYMENT_EVENTS_ENABLED=false`는 결제 이벤트 발행과 예약·결제 간 이벤트 수신을 끕니다.

### 가상계좌 발급

- 결제 준비에서 `VIRTUAL_ACCOUNT`를 선택한 뒤, 프론트는 준비 응답의 `paymentExpiresAt`을 토스 결제창의 `virtualAccount.dueDate`로 넘깁니다. 결제창에서 돌아온 값은 기존 `POST /api/v1/payments/{paymentUuid}/confirm`에 보냅니다.
- 토스 발급 결과와 예약 입금 기한이 일치하면 `WAITING_DEPOSIT`, 계좌 정보, Outbox 이벤트를 같은 트랜잭션에서 기록합니다. 예약 소유자는 승인 응답과 결제 상세에서 계좌 정보를 확인할 수 있습니다.
- Outbox는 `VirtualAccountIssued`를 `nirvana.payment.virtual-account-issued`에 발행합니다. 메시지 키는 예약 UUID이며 본문에는 사용자·예약·결제 UUID, 금액, 입금 기한만 담습니다. 토픽 자동 생성이 꺼진 환경에서는 토픽을 미리 생성합니다.
- 기존 결제 스키마에는 앱을 올리기 전에 `db/migrations/V003__virtual_account_secret.sql`을 적용합니다. 가상계좌 발급 테스트 환경에는 `PAYMENT_VIRTUAL_ACCOUNT_ENABLED=true`, `PAYMENT_ENCRYPTION_KEY`(Base64로 인코딩한 32바이트 키), 토스 테스트 시크릿을 설정합니다. 입금 웹훅과 미입금 취소 흐름을 연결하기 전까지 기본값은 `false`입니다.

### 입금 기한과 카드 환불 알림

- V003 뒤에 `V004__virtual_account_deposit_reminder.sql`을 적용합니다. 1분마다 입금 대기 거래를 검사하고, 기한이 지나지 않았으며 30분 이내인 거래에 `VirtualAccountDepositDueSoon`을 한 번 기록합니다. 거래의 알림 처리 시각과 Outbox는 함께 커밋합니다.
- 카드 취소 실행 또는 PG 재조회가 환불 성공을 확인하면 `RefundSucceeded`를 기록합니다. 토스가 요청 오류로 취소를 확정 거절하면 `RefundFailed`를 기록하고, 결과 불명이면 `UNKNOWN`으로 남겨 재조회합니다.
- 토픽은 각각 `nirvana.payment.virtual-account-deposit-due-soon`, `nirvana.payment.refund-succeeded`, `nirvana.payment.refund-failed`이며 키는 예약 UUID입니다. 환불 payload에 계좌 정보와 PG 오류 코드는 포함하지 않습니다.

### 가상계좌 환불 계좌

- V004 적용 후 `V005__virtual_account_refunds.sql`을 적용합니다. 입금 완료된 가상계좌의 환불은 `WAITING_ACCOUNT`로 기록하고, 같은 트랜잭션에서 `RefundAccountRequested`를 Outbox에 저장합니다.
- 예약 소유자가 `PUT /api/v1/payments/{paymentUuid}/refunds/{refundUuid}/account`로 은행 코드, 계좌번호, 예금주를 입력하면 환불이 `REQUESTED`로 바뀝니다. 계좌번호는 `PAYMENT_ENCRYPTION_KEY`로 암호화하며 API 응답·Kafka에는 계좌 정보를 포함하지 않습니다.
- 토스가 계좌 오류를 확정하면 `WAITING_ACCOUNT`로 되돌리고 계좌 입력 이벤트를 재발행합니다. 수정된 계좌 제출 시에만 다음 PG 멱등 키를 사용합니다. 응답을 못 받은 경우 기존 키를 보존하고 토스 조회에서 기존 환불을 찾습니다.
- `nirvana.payment.refund-account-requested` 토픽의 레코드 키는 예약 UUID입니다. 이 이벤트의 소비와 계좌번호 보관 기한 만료 처리는 후속 작업입니다.
  예약 outbox 발행기는 `OUTBOX_DISPATCH_ENABLED`로 제어합니다.
- 카드 환불 실행과 재확인 작업은 `payment.refund.worker.enabled=true`로 활성화합니다.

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
| `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui/**` | 검사 안 함 |

로컬에서 직접 호출할 때는 `.env`의 `INTERNAL_TOKEN_SECRET` 값을 `X-Internal-Token`에 넣습니다.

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

Gradle과 Docker 빌드는 `com.nirvana:nirvana-internal-auth-filter:0.1.0`을 GitHub Packages에서 받습니다. Actions의 `NIRVANA_PACKAGES_USER` 변수와 `NIRVANA_PACKAGES_TOKEN` Secret을 사용합니다. 로컬 빌드에서도 같은 이름의 환경변수를 사용합니다.

실행 환경에는 Gateway와 같은 32자 이상의 `INTERNAL_TOKEN_SECRET`을 설정합니다. 서비스 간 `/internal/**` 요청에는 `X-Internal-Token`을 전달합니다.
