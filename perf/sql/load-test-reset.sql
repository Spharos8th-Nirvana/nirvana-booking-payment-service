-- 부하 테스트 회차의 예약·자식 행·신청 이벤트를 지우고 좌석을 0으로 되돌린다. 시나리오마다 실행한다.
-- 다른 회차의 데이터는 건드리지 않는다.
SET @scheduleUuid = '44444444-0000-0000-0000-000000000080';

DELETE outbox FROM outboxEvents outbox
  JOIN bookings booking ON booking.uuid = outbox.aggregateUuid
  WHERE booking.scheduleUuid = @scheduleUuid;
DELETE child FROM bookingParticipants child
  JOIN bookings booking ON booking.id = child.bookingId
  WHERE booking.scheduleUuid = @scheduleUuid;
DELETE child FROM bookingStatusHistories child
  JOIN bookings booking ON booking.id = child.bookingId
  WHERE booking.scheduleUuid = @scheduleUuid;
DELETE child FROM bookingTermsAgreements child
  JOIN bookings booking ON booking.id = child.bookingId
  WHERE booking.scheduleUuid = @scheduleUuid;
DELETE FROM bookings WHERE scheduleUuid = @scheduleUuid;

UPDATE scheduleInventory SET reservedCount = 0, version = 0 WHERE scheduleUuid = @scheduleUuid;
