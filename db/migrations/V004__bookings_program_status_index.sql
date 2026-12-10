-- 프로그램 기준 예약 사용 확인(PRG-X-010)용 인덱스. 운영 DB에는 2026-12-10 적용, 다른 환경에 없으면 실행한다.
CREATE INDEX IX_bookings_program_status ON nirvana_booking.bookings (programUuid, status);
