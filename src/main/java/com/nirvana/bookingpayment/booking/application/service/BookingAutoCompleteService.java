package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.CompleteEndedBookingsUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 회차 종료일 다음 날 0시(한국)부터 48시간이 지난 확정 예약을 이용완료로 바꾸고 BookingCompleted를 기록한다. (BK-43, BK-44)
@Slf4j
@Service
@RequiredArgsConstructor
class BookingAutoCompleteService implements CompleteEndedBookingsUseCase {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final Duration COMPLETE_AFTER_END = Duration.ofHours(48);
	private static final String CHANGE_REASON = "회차 종료일 다음 날부터 48시간 경과 자동 이용완료";

	private final LoadBookingPort loadBookingPort;
	private final BookingCompleter bookingCompleter;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	@Override
	public int completeEndedBookings() {
		LocalDate lastEndDate = calculateLastEndDate();
		List<UUID> bookingUuids = loadBookingPort.listConfirmedBookingUuidsEndedOnOrBefore(lastEndDate);
		int completed = 0;
		for (UUID bookingUuid : bookingUuids) {
			if (completeInOwnTransaction(bookingUuid)) {
				completed++;
			}
		}
		log.info("자동 이용완료 배치 종료. lastEndDate={}, candidates={}, completed={}", lastEndDate,
			bookingUuids.size(), completed);
		return completed;
	}

	// 종료일 다음 날 0시부터 48시간이 지났다는 것은 종료일이 (지금 - 48시간)의 한국 날짜보다 이전이라는 뜻이다.
	private LocalDate calculateLastEndDate() {
		return LocalDate.ofInstant(Instant.now(clock).minus(COMPLETE_AFTER_END), KOREA).minusDays(1);
	}

	// 한 건 실패가 나머지를 막지 않게 예약마다 트랜잭션을 나눈다. 실패한 예약은 다음 실행에 다시 본다.
	private boolean completeInOwnTransaction(UUID bookingUuid) {
		try {
			return Boolean.TRUE.equals(transactionTemplate.execute(status -> complete(bookingUuid)));
		} catch (RuntimeException e) {
			log.warn("자동 이용완료 실패, 다음 실행에 다시 시도한다. bookingUuid={}", bookingUuid, e);
			return false;
		}
	}

	// 잠근 뒤 아직 확정일 때만 바꾼다. 다른 서버가 먼저 바꿨으면 건너뛴다.
	private boolean complete(UUID bookingUuid) {
		Booking booking = loadBookingPort.findLockedBooking(bookingUuid).orElse(null);
		if (booking == null || booking.getStatus() != BookingStatus.CONFIRMED) {
			return false;
		}
		bookingCompleter.complete(booking, UpdateByType.SYSTEM, null, CHANGE_REASON);
		return true;
	}
}
