ALTER TABLE nirvana_booking.scheduleInventory
    ADD COLUMN endDate DATE NULL COMMENT '회차 종료일(한국 날짜). NULL이면 시작일 기준으로 이용완료를 판단' AFTER startDate;
