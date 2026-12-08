-- 부하 테스트 뒤 정원 초과가 없는지 확인한다. reservedCount·예약 수·이벤트 수가 모두 정원 이하여야 한다.
SET @scheduleUuid = '44444444-0000-0000-0000-000000000080';

SELECT
  inventory.capacity,
  inventory.reservedCount,
  (SELECT COUNT(*) FROM bookings booking WHERE booking.scheduleUuid = @scheduleUuid) AS bookingCount,
  (SELECT COUNT(*) FROM outboxEvents outbox
    JOIN bookings booking ON booking.uuid = outbox.aggregateUuid
    WHERE booking.scheduleUuid = @scheduleUuid) AS outboxCount
FROM scheduleInventory inventory
WHERE inventory.scheduleUuid = @scheduleUuid;
