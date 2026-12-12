# 결제 준비 동시 요청 MySQL 데드락 수정 검증 (2026-12-12)

## 결론

| | 수정 전 (develop `17c75fe`) | 수정 후 (`fix/payment-prepare-deadlock`) |
| --- | --- | --- |
| 결제 준비 시도 | 100건 | 100건 |
| 실패 | **95건** | **0건** |
| 그중 MySQL 1213 데드락 | **95건** | **0건** |
| InnoDB `LATEST DETECTED DEADLOCK` | 있음 ([before/deadlock-log.txt](before/deadlock-log.txt)) | 없음 |
| 재현 테스트 결과 | FAILED | PASSED |

같은 테스트, 같은 MySQL 이미지, 같은 PC에서 코드만 바꿔 연달아 실행했다.

## 문제

`POST /api/v1/bookings/{bookingUuid}/payments`(결제 준비)를 서로 다른 예약이 동시에 부르면 가끔 500이 났다.
로그는 MySQL 1213(`Deadlock found when trying to get lock`)이고, `PreparePaymentService.prepare`의 `paymentTransactions` INSERT에서 났다.

원인:

1. `prepare`는 거래를 INSERT하기 직전에 `expireReadyAttempts(bookingUuid)`를 부른다.
   이 UPDATE는 `WHERE bookingUuid = ? AND transactionType = ? AND status = 'READY'`였다.
2. 처음 결제 준비하는 예약은 바꿀 행이 없다. 그래도 REPEATABLE READ에서는 `IX_paymentTransactions_booking`의 빈 구간(gap)을 잠근다.
3. gap 잠금끼리는 충돌하지 않아서 예약 A·B가 같은 빈 구간을 함께 잠근다.
   이어서 둘 다 그 구간에 INSERT하려고 하면, 서로 상대의 gap 잠금을 기다린다(insert intention). MySQL이 한쪽을 롤백한다.
4. `lockTarget`(결제 대상 행 잠금)은 같은 예약끼리만 줄을 세워서 다른 예약 사이의 충돌은 못 막는다.

수정 전 InnoDB 기록([before/deadlock-log.txt](before/deadlock-log.txt))에도 그대로 나온다.
두 트랜잭션이 모두 `index IX_paymentTransactions_booking ... lock_mode X`(supremum, 빈 구간)를 잡고,
`lock_mode X insert intention waiting`으로 서로를 기다리다 `WE ROLL BACK TRANSACTION (2)`로 끝난다.

## 수정

`PaymentTransactionPersistenceAdapter.expireReadyAttempts`

- 전: `bookingUuid` 조건으로 바로 UPDATE (0행이어도 빈 구간 잠금)
- 후: READY 거래 id를 잠그지 않고 읽고, **없으면 UPDATE를 보내지 않는다.** 있으면 `WHERE id IN (...) AND status = 'READY'`로 기본키 행만 바꾼다.
- 같은 예약의 결제 준비는 `lockTarget`으로 이미 한 줄로 서므로, 잠그지 않고 읽어도 그사이 같은 예약의 READY가 끼어들지 않는다.
- 예약 취소 이벤트(`HandleBookingRefundEventService`)도 같은 메서드를 써서 함께 바뀐다.

## 검증 방법

테스트: `PreparePaymentConcurrencyTest` (`src/test/java/.../payment/application/service/`)

- Testcontainers `mysql:8.0`(8.0.46), 기본 격리 수준 REPEATABLE READ
- 테이블은 엔티티 기준으로 Hibernate가 만든다. 팀 DDL `08_payment.sql`(11/28)이 지금 엔티티보다 오래됐기 때문이다.
  대신 데드락에 관여하는 `IX_paymentTransactions_booking (bookingUuid, transactionType, status)`는 팀 DDL과 똑같이 만든다.
- 서로 다른 예약 20건이 같은 순간에 출발해 결제 준비(CARD)를 하고, 이를 5번 반복한다(총 100건).
  매 회차 빈 테이블에서 시작한다. 빈 구간이 가장 넓어서 예전 코드라면 데드락이 가장 잘 나는 조건이다.
- 확인하는 것: 실패 0건, 예약마다 READY 거래가 1건 이하.
- 공유된 k6 측정(가상 사용자 5명, 약 0.8%)보다 실패율이 훨씬 높은 건 일부러 동시성을 극단으로 몰았기 때문이다.

수정 전 결과는 수정 코드(`PaymentTransactionPersistenceAdapter`, `PaymentTransactionJpaRepository`)만 develop 상태로 되돌리고 같은 테스트를 돌려 얻었다.

함께 돌린 회귀 테스트(수정 후):

| 테스트 | 결과 |
| --- | --- |
| `PaymentTransactionPersistenceAdapterTest` (단위, 새로 추가) | 2/2 통과 |
| `PaymentTransactionPersistenceAdapterTest$WithDatabase` (H2, 새로 추가) | 2/2 통과 |
| `CardApprovalTransactionTest` (기존 결제 흐름) | 32/32 통과 |

## 파일

저장소에는 이 문서와 `before/deadlock-log.txt`만 커밋했다. 나머지 원본(약 1.2MB)은 측정한 PC에 남아 있고, 필요하면 PR에 첨부한다.

| 파일 | 내용 |
| --- | --- |
| `before/summary.txt`, `after/summary.txt` | 시도·실패·데드락 수 |
| `before/deadlock-log.txt` | InnoDB 데드락 기록 발췌 (두 트랜잭션, 잡은 잠금, 기다린 잠금, 롤백된 쪽) |
| `before/innodb-status.txt`, `after/innodb-status.txt` | 테스트 끝 시점 `SHOW ENGINE INNODB STATUS` 전체. 수정 후에는 `LATEST DETECTED DEADLOCK` 항목이 없다 |
| `before/junit-result.xml` | 수정 전 JUnit 결과. 실패 메시지에 95건의 `CannotAcquireLockException ... Deadlock found` |
| `after/junit-result.xml` | 수정 후 JUnit 결과 (통과) |
| `after/junit-adapter-*.xml`, `after/junit-card-approval-regression.xml` | 회귀 테스트 결과 |
| `*/gradle-output.txt` | Gradle 실행 출력 |

## 실행 환경

- Windows 11, JDK 21.0.5 (Temurin), Gradle 9.8.2, Docker 29.6.2, `mysql:8.0` (8.0.46)
- 다시 돌리기: Docker를 켜고 `./gradlew test --tests "*PreparePaymentConcurrencyTest*"` (Docker가 없으면 건너뛴다)
- `summary.txt`와 `innodb-status.txt`는 측정할 때만 테스트에 임시로 넣은 출력 코드로 만들었다. 커밋한 테스트에는 이 코드가 없다.

## 한계

- 서비스 계층(`PreparePaymentService`)과 DB만 검증한다. 게이트웨이·Kafka를 거친 전체 흐름(k6)은 다시 돌리지 않았다.
- 운영 DB의 실제 행 분포와 인덱스는 확인 범위 밖이다. 다만 원인 인덱스는 팀 DDL에 있는 그대로다.
