ALTER TABLE nirvana_booking.scheduleInventory
    ADD COLUMN endsAt DATETIME NULL COMMENT '회차 종료 시각(UTC). NULL이면 시작일 기준으로 이용완료를 판단' AFTER startDate;
