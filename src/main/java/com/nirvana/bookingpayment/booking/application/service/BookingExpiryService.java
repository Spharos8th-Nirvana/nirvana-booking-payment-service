package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.in.ExpireOverdueBookingsUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentStatus;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentStatusPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 기한이 지난 결제대기 예약마다 결제 상태를 묻고, 유효한 결제가 없을 때만 기한 만료로 취소한다. (BK-42)
@Slf4j
@Service
@RequiredArgsConstructor
class BookingExpiryService implements ExpireOverdueBookingsUseCase {

	// 한 번에 다룰 예약 수. 남은 예약은 다음 실행에서 이어서 본다.
	private static final int BATCH_SIZE = 100;

	private final LoadBookingPort loadBookingPort;
	private final LoadBookingPaymentStatusPort loadBookingPaymentStatusPort;
	private final BookingExpirer bookingExpirer;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	@Override
	public int expireOverdueBookings() {
		LocalDateTime now = LocalDateTime.now(clock);
		List<UUID> bookingUuids = loadBookingPort.listOverduePendingBookingUuids(now, BATCH_SIZE);
		int expired = 0;
		for (UUID bookingUuid : bookingUuids) {
			if (expireIfUnpaid(bookingUuid, now)) {
				expired++;
			}
		}
		if (!bookingUuids.isEmpty()) {
			log.info("결제 기한 만료 배치 종료. now={}, candidates={}, expired={}", now, bookingUuids.size(), expired);
		}
		return expired;
	}

	// 한 건 실패가 나머지를 막지 않게 예약마다 따로 처리한다. 실패한 예약은 다음 실행에 다시 본다.
	private boolean expireIfUnpaid(UUID bookingUuid, LocalDateTime now) {
		try {
			if (!hasNoValidPayment(bookingUuid)) {
				return false;
			}
			return Boolean.TRUE.equals(transactionTemplate.execute(status -> expire(bookingUuid, now)));
		} catch (RuntimeException e) {
			log.warn("결제 기한 만료 처리 실패, 다음 실행에 다시 시도한다. bookingUuid={}", bookingUuid, e);
			return false;
		}
	}

	// 성공·진행 중이거나 확인할 수 없으면 취소하지 않는다. 잠금을 오래 잡지 않게 트랜잭션 밖에서 묻는다.
	private boolean hasNoValidPayment(UUID bookingUuid) {
		Optional<BookingPaymentStatus> status = loadBookingPaymentStatusPort.findPaymentStatus(bookingUuid);
		if (status.isEmpty()) {
			log.info("결제 상태를 확인하지 못해 건너뛴다. bookingUuid={}", bookingUuid);
			return false;
		}
		return status.get() == BookingPaymentStatus.NONE;
	}

	// 잠근 뒤 아직 기한이 지난 결제대기일 때만 취소한다. 그사이 확정·취소됐으면 건너뛴다.
	private boolean expire(UUID bookingUuid, LocalDateTime now) {
		Booking booking = loadBookingPort.findLockedBooking(bookingUuid).orElse(null);
		if (booking == null || !booking.isPaymentOverdue(now)) {
			return false;
		}
		bookingExpirer.expire(booking);
		return true;
	}
}
