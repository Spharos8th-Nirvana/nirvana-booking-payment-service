-- 로컬 개발용 테스트 데이터. 앱이 자동 실행하지 않으며 README의 docker exec 방법으로 직접 넣는다.
-- 고정 키로 INSERT ... ON DUPLICATE KEY UPDATE 하므로 여러 번 실행해도 된다. 예약 데이터는 넣지 않는다.
-- DATETIME은 UTC, DATE(startDate)는 한국 날짜다. 날짜는 실행 시점 기준으로 다시 계산된다.
SET NAMES utf8mb4;
SET time_zone = '+00:00';

-- 사찰 판매 게이트: 1번은 예약 가능, 2번은 상태 변경 중이라 예약 불가
INSERT INTO templeGates (templeUuid, templeName, status, statusChanging, maxConcurrentCapacity, sourceVersion)
VALUES
  ('11111111-0000-0000-0000-000000000001', '테스트사찰 하나', 'ACTIVE', FALSE, NULL, 1),
  ('11111111-0000-0000-0000-000000000002', '테스트사찰 둘', 'ACTIVE', TRUE, NULL, 1)
AS new
ON DUPLICATE KEY UPDATE
  templeName = new.templeName, status = new.status, statusChanging = new.statusChanging,
  maxConcurrentCapacity = new.maxConcurrentCapacity, sourceVersion = new.sourceVersion;

-- 프로그램 사본: 1·2번은 1번 사찰, 3번은 2번 사찰(상태 변경 중)
INSERT INTO programReferences (programUuid, templeUuid, templeName, name, category, adultPrice, youthPrice,
  status, adminSuspended, sourceVersion)
VALUES
  ('22222222-0000-0000-0000-000000000001', '11111111-0000-0000-0000-000000000001', '테스트사찰 하나',
   '테스트 1박 2일 템플스테이', 'TEMPLE_STAY', 80000, 50000, 'ACTIVE', FALSE, 1),
  ('22222222-0000-0000-0000-000000000002', '11111111-0000-0000-0000-000000000001', '테스트사찰 하나',
   '테스트 사찰음식 체험', 'TEMPLE_FOOD', 30000, 20000, 'ACTIVE', FALSE, 1),
  ('22222222-0000-0000-0000-000000000003', '11111111-0000-0000-0000-000000000002', '테스트사찰 둘',
   '테스트 1박 2일 휴식형', 'TEMPLE_STAY', 70000, 40000, 'ACTIVE', FALSE, 1)
AS new
ON DUPLICATE KEY UPDATE
  templeUuid = new.templeUuid, templeName = new.templeName, name = new.name, category = new.category,
  adultPrice = new.adultPrice, youthPrice = new.youthPrice, status = new.status,
  adminSuspended = new.adminSuspended, sourceVersion = new.sourceVersion;

-- 환불 규정 사본: 사찰마다 1개 (7일 전까지 100%, 3일 전까지 50%)
INSERT INTO policyReferences (templeUuid, policySetUuid, versionNo, rules, sourceVersion)
VALUES
  ('11111111-0000-0000-0000-000000000001', '33333333-0000-0000-0000-000000000001', 1,
   '[{"deadlineDaysBefore":7,"refundRate":100},{"deadlineDaysBefore":3,"refundRate":50}]', 1),
  ('11111111-0000-0000-0000-000000000002', '33333333-0000-0000-0000-000000000002', 1,
   '[{"deadlineDaysBefore":7,"refundRate":100},{"deadlineDaysBefore":3,"refundRate":50}]', 1)
AS new
ON DUPLICATE KEY UPDATE
  policySetUuid = new.policySetUuid, versionNo = new.versionNo, rules = new.rules,
  sourceVersion = new.sourceVersion;

-- 회차 재고: 1번 사찰 여유 / 거의 마감 / 마감, 2번 사찰 여유(사찰 상태로 거절 시험용). startDate는 한국 날짜 기준 30~33일 뒤
INSERT INTO scheduleInventory (scheduleUuid, programUuid, templeUuid, startDate, capacity, saleVersion,
  reservedCount, bookable, version)
VALUES
  ('44444444-0000-0000-0000-000000000001', '22222222-0000-0000-0000-000000000001',
   '11111111-0000-0000-0000-000000000001', DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) + INTERVAL 30 DAY,
   20, 1, 0, TRUE, 0),
  ('44444444-0000-0000-0000-000000000002', '22222222-0000-0000-0000-000000000001',
   '11111111-0000-0000-0000-000000000001', DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) + INTERVAL 31 DAY,
   10, 1, 9, TRUE, 0),
  ('44444444-0000-0000-0000-000000000003', '22222222-0000-0000-0000-000000000002',
   '11111111-0000-0000-0000-000000000001', DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) + INTERVAL 32 DAY,
   5, 1, 5, TRUE, 0),
  ('44444444-0000-0000-0000-000000000004', '22222222-0000-0000-0000-000000000003',
   '11111111-0000-0000-0000-000000000002', DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) + INTERVAL 33 DAY,
   20, 1, 0, TRUE, 0)
AS new
ON DUPLICATE KEY UPDATE
  programUuid = new.programUuid, templeUuid = new.templeUuid, startDate = new.startDate,
  capacity = new.capacity, saleVersion = new.saleVersion, reservedCount = new.reservedCount,
  bookable = new.bookable, version = new.version;

-- 약관: 적용 중(필수) / 적용 예정(필수) / 초안(선택, effectiveAt NULL). 모두 공통 약관
INSERT INTO bookingTerms (uuid, programUuid, code, title, content, version, required, active, effectiveAt,
  createdBy, updatedBy)
VALUES
  ('55555555-0000-0000-0000-000000000001', NULL, 'PRIVACY_REQUIRED', '개인정보 수집·이용 동의 (필수)',
   '테스트용 약관 본문입니다. (적용 중)', '1.0', TRUE, TRUE, UTC_TIMESTAMP() - INTERVAL 30 DAY,
   '99999999-0000-0000-0000-000000000001', '99999999-0000-0000-0000-000000000001'),
  ('55555555-0000-0000-0000-000000000002', NULL, 'THIRD_PARTY_PROVISION', '개인정보 제3자 제공 동의 (필수)',
   '테스트용 약관 본문입니다. (적용 예정)', '1.0', TRUE, TRUE, UTC_TIMESTAMP() + INTERVAL 30 DAY,
   '99999999-0000-0000-0000-000000000001', '99999999-0000-0000-0000-000000000001'),
  ('55555555-0000-0000-0000-000000000003', NULL, 'PRIVACY_OPTIONAL', '개인정보 수집·이용 동의 (선택)',
   '테스트용 약관 본문입니다. (초안)', '1.0', FALSE, TRUE, NULL,
   '99999999-0000-0000-0000-000000000001', '99999999-0000-0000-0000-000000000001')
AS new
ON DUPLICATE KEY UPDATE
  programUuid = new.programUuid, code = new.code, title = new.title, content = new.content,
  version = new.version, required = new.required, active = new.active, effectiveAt = new.effectiveAt,
  updatedBy = new.updatedBy;
