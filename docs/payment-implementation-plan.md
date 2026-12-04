# Payment 구현 계획

Booking과 Payment를 한 Spring Boot 앱에서 각각 헥사고날 모듈로 구현한다. 같은 MySQL 인스턴스에 `nirvana_booking`, `nirvana_payment` 두 스키마를 사용한다. 구현 시 [Payment 모듈 설계 규칙](../src/main/java/com/nirvana/bookingpayment/payment/AGENTS.md)을 따른다.

기준 명세는 2026-12-02 결제 명세의 Payment, Payment API, 에러 코드, DDL 반영 필요 시트다. Booking과의 연동은 앱 내부 호출이고 Kafka는 Notification 알림에 사용한다. 각 브랜치는 최신 `develop`에서 만들고 `develop`으로 PR을 연다. PR에는 관련 이슈, API·DDL·이벤트 변경, 검증 결과를 기록한다.

## 공개 순서와 선행 검증

- 카드의 공개 대상 지정은 PR 1에 반영하고 결제 흐름은 PR 4 검증 후 공개한다. 가상계좌는 테스트 환경에서 검증하고 PR 7까지 완료한 뒤 공개한다.
- PR 2에서 동일 거래의 승인, `orderId` 조회, `paymentKey` 조회를 실측한다. `orderId` 조회에 쓸 개별 연동 테스트 시크릿 키와 결제창 키 조합을 검증한 뒤 조회 경로를 확정한다.
- 가상계좌 테스트 웹훅은 팀 개발 Gateway의 고정 HTTPS URL로 받는다. 팀 환경 준비 전에는 로컬 HTTPS 터널을 사용한다.
- DDL은 사용하는 기능 PR과 함께 리뷰한다. DDL이 별도 저장소에 있으면 해당 PR을 선행 의존성으로 연결한다.

## PR 1 · [#41](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/41) · `feature/41-payment-prepare`

- `feat(payment): 결제 시도 모델과 거래 저장 구현` — `READY`, `orderId=paymentUuid`, 사용자 UUID·만료 시각·상태 이력, `(bookingUuid, idempotencyKey)` 유니크 제약.
- `feat(booking): 결제 대상 조회 유스케이스 추가` — `getPaymentTarget`으로 소유자·금액·기한·상태·주문명을 제공한다.
- `feat(payment): 결제 준비와 거래 조회 API 추가` — 준비·목록·상세와 카드 재시도를 구현한다. HTTP 조회는 소유 USER·ADMIN으로 제한한다.

검증은 동일 키·본문의 같은 거래 반환, 다른 본문 충돌, 결제 수단 고정, 카드 재시도의 새 거래 생성과 기존 기한 유지다.

## PR 2 · [#42](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/42) · `feature/42-toss-card-adapter`

- `feat(payment): 결제 승인·조회·취소 PG 포트 정의`
- `feat(payment): 토스 승인·조회·취소 어댑터 구현`
- `test(payment): 토스 테스트 키와 카드 API 계약 검증`

서버가 테스트 키로 같은 거래를 승인하고 두 조회 경로에서 확인한다. 취소 내역을 읽고 `TossPayments-Test-Code`로 카드 거절을 재현한다. [코어 API](https://docs.tosspayments.com/reference) · [테스트 환경](https://docs.tosspayments.com/guides/v2/get-started/environment)

## PR 3 · [#43](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/43) · `feature/43-card-refund`

- `feat(payment): 환불 접수와 잔여 환불액 검증 구현` — 원결제, 환불 유형, `cancelRequestKey`, 0원·부분·전액 환불 규칙을 적용한다. 잔여액에는 `FAILED`를 제외한 환불 접수액을 반영한다.
- `feat(booking): 예약 취소와 환불 접수를 같은 트랜잭션으로 연결`
- `feat(payment): 커밋 이후 카드 환불 실행과 PG 결과 재확인 구현` — 취소 `transactionKey`와 PG 멱등키를 저장한다.

전액·부분 취소, 동일 키 재호출, 동시 환불 접수와 예약 취소 롤백을 검증한다. Booking 취소 유스케이스 일정이 다르면 연동 커밋과 롤백 검증을 Booking 취소 PR에 함께 둔다.

## PR 4 · [#44](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/44) · `feature/44-card-confirm`

- `feat(booking): 결제 성공 반영과 조건부 예약 확정 구현` — `CONFIRMED`, `ALREADY_CONFIRMED`, `DUPLICATE`, `NOT_PAYABLE`을 반환한다.
- `feat(payment): 카드 승인 API와 재호출 처리 구현` — 소유권·기한·주문 ID·금액을 검증한다. 응답의 실제 금액도 대조하고 응답 유실은 `UNKNOWN`으로 기록해 재조회한다.
- `feat(payment): 승인 저장과 예약 반영 및 보상 환불 접수 연결` — 중복 성공은 `DUP:{paymentUuid}`, 늦은 성공은 `LATE:{paymentUuid}`로 환불을 접수한다.

승인·확정 경합, 동일 `paymentKey` 재호출, 금액 불일치의 PG 호출 차단, Booking 반영 실패 시 결제 저장 롤백을 검증한다.

## PR 5 · [#45](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/45) · `feature/45-virtual-account-refund`

- `feat(payment): 환불 계좌 대기 상태와 암호화 저장 구현` — 계좌가 없으면 `WAITING_ACCOUNT`로 접수하고 계좌번호는 AES-256-GCM으로 암호화하며 응답에서 마스킹한다.
- `feat(payment): 소유 사용자 환불 계좌 입력 API 추가`
- `feat(payment): 가상계좌 환불과 계좌 오류 재입력 처리 구현` — 동일 `refundUuid`를 유지한다. 확정 계좌 오류 후 정보가 바뀐 요청에 새 PG 멱등키를 발급한다. 응답 유실 시 기존 키를 유지한다.

계좌 오류 → 계좌 수정 → 환불 성공과 응답 유실 후 중복 방지를 검증한다. 환불 식별자와 PG 멱등키를 구분하도록 결제 명세에 반영한다.

## PR 6 · [#46](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/46) · `feature/46-virtual-account-deposit`

- `feat(payment): 가상계좌 발급 정보와 secret 저장 구현` — confirm에서 발급하고 `WAITING_DEPOSIT`으로 저장한다. 예약 만료 시각과 PG 입금 기한을 대조한다. 발급 응답의 `secret`을 암호화한다.
- `feat(payment): 토스 웹훅 검증과 비동기 수신 처리 구현` — 서명·전송 시각과 입금 콜백의 `secret`을 검증한다. 수신 기록 후 10초 안에 응답한다.
- `feat(payment): PG 재조회 기반 입금 반영과 중복 통지 처리 구현` — PR 4의 성공 반영을 재사용한다. 입금 오류로 PG가 `DONE`에서 대기 상태로 돌아오면 내부 성공을 유지하고 `needsReview`를 기록한다.

실제 테스트 웹훅으로 모의 입금을 확인하고, 재전송 및 두 이벤트의 중복에 예약 확정·환불 접수가 한 번만 실행되는지 검증한다. Gateway 공개 경로 변경과 병합 순서를 맞춘다. [가상계좌 테스트 입금](https://docs.tosspayments.com/guides/v2/payment-window/integration-virtual-account) · [웹훅 이벤트](https://docs.tosspayments.com/reference/using-api/webhook-events)

## PR 7 · [#47](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/47) · `feature/47-payment-expiry`

- `feat(payment): 예약 만료 전 결제 상태 재확인 구현` — Booking `BK-42`에 `VALID_SUCCESS(approvedAt)`, `UNKNOWN`, `NONE`을 반환한다.
- `feat(payment): 미결제 카드 만료와 가상계좌 입금 전 취소 구현` — PG 조회 후 미결제 카드는 `EXPIRED`로 종료한다. 미입금 계좌의 명시적 취소는 PG 전액 취소 후 `CANCELED`로 기록한다. 기한이 지난 `WAITING_DEPOSIT`은 1분 주기 작업에서 재확인한다.
- `test(payment): 입금·취소·예약 만료 경합 검증`

별도 웹훅 없이 입금 기한이 끝나는 경우, 입금과 취소가 겹치는 경우, 결과 불명인 경우를 검증하고 가상계좌 공개 조건을 충족한다.

## PR 8 · [#48](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/48) · `feature/48-payment-recovery`

- `feat(payment): 결제 복구 스케줄과 작업 선점 구현` — 1분마다 `UNKNOWN`과 생성 후 10분이 지난 `READY`를 재조회한다. 여러 인스턴스의 중복 처리를 방지한다.
- `feat(payment): 사용자 환불 조회와 관리자 확인 대상 조회 추가` — 사용자 표시 상태, 실패·결과 불명 목록과 상세, `needsReview` 목록을 제공한다.
- `feat(payment): 관리자 PG 재확인과 실패 환불 재시도 구현` — 재확인은 조회·동기화다. `FAILED` 재시도는 새 `refundUuid`로 접수한다.
- `feat(payment): 환불 완료 30일 경과 계좌번호 파기 작업 추가`

자동 복구와 수동 복구, 다중 인스턴스 선점, 실패 이력 보존, 일일 파기를 검증한다.

## PR 9 · [#49](https://github.com/Spharos8th-Nirvana/nirvana-booking-payment-service/issues/49) · `feature/49-payment-notifications`

- `feat(payment): 가상계좌·환불 알림 outbox 기록 구현`
- `feat(payment): 입금 기한 30분 전 알림 작업 추가` — `depositDueNotifiedAt`과 outbox를 함께 기록한다.
- `feat(payment): 커밋된 알림 이벤트 Kafka 발행 구현` — Notification과 발급, 기한 안내, 환불 완료·실패, 계좌 입력 요청의 이벤트 계약을 맞춘다.

계좌번호와 `secret`은 이벤트에서 제외한다. 상태 변경 롤백, 발행 작업 재시작, 기한 알림 중복 생성 방지를 검증한다.
