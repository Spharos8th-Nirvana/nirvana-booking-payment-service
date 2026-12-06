-- 예약 신청 부하 테스트용 정원 1석 회차. db/local-seed.sql을 먼저 넣은 뒤 실행한다. (BK-07)
-- 1번 사찰·1번 프로그램(숙박형)에 붙이며, 여러 번 실행해도 같은 값으로 돌아간다.
SET NAMES utf8mb4;
SET time_zone = '+00:00';

INSERT INTO scheduleInventory (scheduleUuid, programUuid, templeUuid, startDate, capacity, saleVersion,
  reservedCount, bookable, version)
VALUES
  ('44444444-0000-0000-0000-000000000080', '22222222-0000-0000-0000-000000000001',
   '11111111-0000-0000-0000-000000000001', DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) + INTERVAL 40 DAY,
   1, 1, 0, TRUE, 0)
AS new
ON DUPLICATE KEY UPDATE
  programUuid = new.programUuid, templeUuid = new.templeUuid, startDate = new.startDate,
  capacity = new.capacity, saleVersion = new.saleVersion, reservedCount = new.reservedCount,
  bookable = new.bookable, version = new.version;
