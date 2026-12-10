-- 동시성 테스트용 복사본. 원본은 nirvana-app/db/schema/07_booking.sql이며, 원본이 바뀌면 그대로 다시 복사한다.
-- =====================================================================
-- nirvana_booking  재고와 예약
-- 재고, 프로그램 가격 사본, 사찰 판매 게이트, 환불 정책 사본은 서로 다른 루트라 외래키가 없다.
-- 예약 참가자·상태 이력·약관 동의만 예약의 자식(약관은 기준정보)이다.
-- 금액은 programReferences, 환불 규정은 policyReferences 에서 복사해 예약 행에 박제한다.
-- 클라이언트가 보낸 가격과 환불 규정은 쓰지 않는다.
-- 발행: BookingPlaced, BookingConfirmed, BookingCanceled, BookingCompleted,
--       BookingNoShow, BookingExpired, InventoryChanged
-- 소비: ProgramUpserted, ScheduleUpserted, ScheduleSaleChanged,
--       TempleUpserted, TempleStatusChanged, CancellationPolicyActivated,
--       PaymentSucceeded, PaymentFailed, RefundSucceeded
-- 화면은 nirvana_booking_query.
-- =====================================================================
SET NAMES utf8mb4;

CREATE SCHEMA IF NOT EXISTS `nirvana_booking` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `nirvana_booking`;

CREATE TABLE `scheduleInventory` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `scheduleUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `programUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `templeUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `startDate` DATE NOT NULL,
  `endDate` DATE NULL COMMENT '회차 종료일(한국 날짜). NULL이면 시작일 기준으로 이용완료를 판단',
  `capacity` INT NOT NULL COMMENT '프로그램 이벤트의 정원을 max 로 반영한 값',
  `saleVersion` INT NOT NULL DEFAULT 1 COMMENT '마지막으로 반영한 판매 상태 버전',
  `reservedCount` INT NOT NULL DEFAULT 0 COMMENT '결제 대기 + 확정. 프로그램 이벤트로 다시 계산하지 않는다',
  `bookable` BOOLEAN NOT NULL DEFAULT TRUE,
  `version` INT NOT NULL DEFAULT 0,
  `createdAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updatedAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `updatedBy` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_scheduleInventory_scheduleUuid` (`scheduleUuid`),
  KEY `IX_scheduleInventory_program_date` (`programUuid`, `startDate`),
  CONSTRAINT `CK_scheduleInventory_capacity` CHECK (`capacity` >= 1),
  CONSTRAINT `CK_scheduleInventory_reserved` CHECK (`reservedCount` >= 0 AND `reservedCount` <= `capacity`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='회차 재고 루트. 예약 행이 외래키로 가리키지 않는다';

CREATE TABLE `programReferences` (
  `programUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `templeUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `templeName` VARCHAR(100) NOT NULL,
  `name` VARCHAR(150) NOT NULL,
  `category` ENUM('TEMPLE_STAY', 'TEMPLE_FOOD', 'MINDFULNESS', 'SEON_MUDO', 'OTHER') NOT NULL,
  `adultPrice` INT NOT NULL,
  `youthPrice` INT NOT NULL,
  `status` ENUM('ACTIVE', 'SUSPENDED') NOT NULL,
  `adminSuspended` BOOLEAN NOT NULL DEFAULT FALSE,
  `sourceVersion` BIGINT NOT NULL,
  `updatedAt` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`programUuid`),
  KEY `IX_programReferences_templeUuid` (`templeUuid`),
  CONSTRAINT `CK_programReferences_price` CHECK (`adultPrice` >= 0 AND `youthPrice` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='명령 사본. 예약 금액과 상품명 박제용. 화면 조회 금지';

CREATE TABLE `templeGates` (
  `templeUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `templeName` VARCHAR(100) NOT NULL,
  `status` ENUM('PREPARING', 'ACTIVE', 'INACTIVE', 'CLOSED') NOT NULL,
  `statusChanging` BOOLEAN NOT NULL,
  `maxConcurrentCapacity` INT NULL,
  `sourceVersion` BIGINT NOT NULL,
  `updatedAt` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`templeUuid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='명령 사본. statusChanging 이면 예약을 받지 않는다';

CREATE TABLE `policyReferences` (
  `templeUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `policySetUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `versionNo` INT NOT NULL,
  `rules` JSON NOT NULL COMMENT '[{deadlineDaysBefore, refundRate}, ...]',
  `sourceVersion` BIGINT NOT NULL,
  `updatedAt` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`templeUuid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='명령 사본. 예약 행의 refundPolicySnapshot 으로 복사한다';

CREATE TABLE `bookings` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `uuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `bookingNumber` VARCHAR(30) NOT NULL,
  `scheduleUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `userUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `programUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `templeUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `programTitle` VARCHAR(150) NOT NULL COMMENT '예약 당시 프로그램명',
  `adultCount` INT NOT NULL DEFAULT 0,
  `youthCount` INT NOT NULL DEFAULT 0,
  `totalPrice` INT NOT NULL COMMENT '상품 금액(원). 결제 금액과 같다',
  `status` ENUM('PENDING_PAYMENT', 'CONFIRMED', 'COMPLETED', 'CANCELED', 'NOSHOW') NOT NULL DEFAULT 'PENDING_PAYMENT',
  `contactName` VARCHAR(50) NOT NULL,
  `contactPhone` VARCHAR(20) NOT NULL COMMENT '숫자만 10~11자리',
  `contactAge` INT NULL,
  `contactGender` ENUM('MALE', 'FEMALE') NULL,
  `contactType` ENUM('ADULT', 'YOUTH') NULL,
  `contactCountryCode` CHAR(2) NULL,
  `contactRegion` VARCHAR(50) NULL,
  `contactEmail` VARCHAR(255) NULL,
  `requestNote` VARCHAR(200) NULL,
  `expiresAt` DATETIME NOT NULL COMMENT '신청 시각 + 3시간. 가상계좌 만료와 같고 연장하지 않는다',
  `idempotencyKey` VARCHAR(100) NOT NULL COMMENT '예약 신청 멱등키. 재시도해도 예약은 한 건',
  `policySetUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `confirmedPaymentUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '확정시킨 결제. 다른 결제가 오면 DUPLICATE 환불',
  `refundPolicySnapshot` JSON NOT NULL,
  `version` INT NOT NULL DEFAULT 0,
  `createdAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updatedAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_bookings_uuid` (`uuid`),
  UNIQUE KEY `UK_bookings_bookingNumber` (`bookingNumber`),
  UNIQUE KEY `UK_bookings_user_idempotency` (`userUuid`, `idempotencyKey`),
  UNIQUE KEY `UK_bookings_confirmedPaymentUuid` (`confirmedPaymentUuid`),
  KEY `IX_bookings_status_expiresAt` (`status`, `expiresAt`),
  KEY `IX_bookings_userUuid_createdAt` (`userUuid`, `createdAt`),
  KEY `IX_bookings_schedule_status` (`scheduleUuid`, `status`),
  KEY `IX_bookings_temple_status` (`templeUuid`, `status`),
  KEY `IX_bookings_program_status` (`programUuid`, `status`),
  CONSTRAINT `CK_bookings_headcount` CHECK (
    `adultCount` >= 0 AND `youthCount` >= 0 AND (`adultCount` + `youthCount`) >= 1
  ),
  CONSTRAINT `CK_bookings_money` CHECK (`totalPrice` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='예약 루트. 재고 행과 외래키를 걸지 않고 같은 트랜잭션에서 재고를 잠근다';

CREATE TABLE `bookingParticipants` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `bookingId` BIGINT NOT NULL,
  `isRepresentative` BOOLEAN NOT NULL DEFAULT FALSE,
  `name` VARCHAR(50) NOT NULL,
  `age` INT NOT NULL,
  `gender` ENUM('MALE', 'FEMALE') NULL COMMENT '숙박형은 서비스에서 필수로 검증',
  `countryCode` CHAR(2) NULL,
  `phone` VARCHAR(20) NULL,
  `email` VARCHAR(255) NULL,
  `type` ENUM('ADULT', 'YOUTH') NOT NULL,
  `price` INT NOT NULL COMMENT '참가자별 적용 금액',
  `createdAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updatedAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `representativeOfBookingId` BIGINT AS (IF(`isRepresentative` = TRUE, `bookingId`, NULL)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_bookingParticipants_representative` (`representativeOfBookingId`),
  KEY `IX_bookingParticipants_bookingId` (`bookingId`),
  CONSTRAINT `FK_bookings_TO_bookingParticipants` FOREIGN KEY (`bookingId`) REFERENCES `bookings` (`id`),
  CONSTRAINT `CK_bookingParticipants_price` CHECK (`price` >= 0),
  CONSTRAINT `CK_bookingParticipants_age` CHECK (`age` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Booking 자식. 대표는 최대 한 명이고, 예약 생성 트랜잭션이 그 한 명을 넣는다';

CREATE TABLE `bookingStatusHistories` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `bookingId` BIGINT NOT NULL,
  `updateByType` ENUM('USER', 'OPERATOR', 'ADMIN', 'SYSTEM') NOT NULL,
  `updateBy` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '시스템 변경 시 NULL',
  `status` ENUM('PENDING_PAYMENT', 'CONFIRMED', 'COMPLETED', 'CANCELED', 'NOSHOW') NOT NULL,
  `changeReason` VARCHAR(255) NULL COMMENT '사유 코드 또는 짧은 메모. 연락처·계좌 원문 금지',
  `createdAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `IX_bookingStatusHistories_booking` (`bookingId`, `createdAt`),
  CONSTRAINT `FK_bookings_TO_bookingStatusHistories` FOREIGN KEY (`bookingId`) REFERENCES `bookings` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Booking 자식';

CREATE TABLE `bookingTerms` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `uuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `programUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '공통 약관은 NULL',
  `code` VARCHAR(30) NOT NULL COMMENT 'PRIVACY_REQUIRED, THIRD_PARTY_PROVISION, PRIVACY_OPTIONAL',
  `title` VARCHAR(100) NOT NULL,
  `content` TEXT NOT NULL,
  `version` VARCHAR(20) NOT NULL,
  `required` BOOLEAN NOT NULL DEFAULT TRUE,
  `active` BOOLEAN NOT NULL DEFAULT TRUE,
  `effectiveAt` DATETIME NULL COMMENT '적용 시작일 이후로는 수정 불가',
  `createdBy` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `updatedBy` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `createdAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updatedAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_bookingTerms_uuid` (`uuid`),
  KEY `IX_bookingTerms_code_active` (`code`, `active`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='기준정보';

CREATE TABLE `bookingTermsAgreements` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `bookingId` BIGINT NOT NULL,
  `bookingTermsId` BIGINT NOT NULL,
  `agreed` BOOLEAN NOT NULL,
  `createdAt` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_bookingTermsAgreements_booking_terms` (`bookingId`, `bookingTermsId`),
  CONSTRAINT `FK_bookings_TO_bookingTermsAgreements` FOREIGN KEY (`bookingId`) REFERENCES `bookings` (`id`),
  CONSTRAINT `FK_bookingTerms_TO_bookingTermsAgreements` FOREIGN KEY (`bookingTermsId`) REFERENCES `bookingTerms` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Booking 자식이면서 약관 기준정보를 가리킨다';

CREATE TABLE `outboxEvents` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `eventId` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `aggregateType` VARCHAR(50) NOT NULL COMMENT 'BOOKING / INVENTORY',
  `aggregateUuid` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `eventType` VARCHAR(80) NOT NULL,
  `payload` JSON NOT NULL,
  `status` ENUM('PENDING', 'PUBLISHED', 'FAILED') NOT NULL DEFAULT 'PENDING',
  `attemptCount` INT NOT NULL DEFAULT 0,
  `nextAttemptAt` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `lastError` VARCHAR(500) NULL,
  `createdAt` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `publishedAt` DATETIME(6) NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_outboxEvents_eventId` (`eventId`),
  KEY `IX_outboxEvents_dispatch` (`status`, `nextAttemptAt`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `processedEvents` (
  `eventId` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `eventType` VARCHAR(80) NOT NULL,
  `processedAt` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (`eventId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='프로그램·사찰·결제 이벤트 멱등 키';
