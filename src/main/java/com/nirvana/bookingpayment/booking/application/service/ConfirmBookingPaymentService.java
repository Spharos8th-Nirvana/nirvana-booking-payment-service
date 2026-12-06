package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.ConfirmBookingPaymentUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentConfirmationPort.FailureReason;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ConfirmBookingPaymentService implements ConfirmBookingPaymentUseCase {
	private final BookingPaymentConfirmationPort confirmations;
	private final SaveBookingPort bookings;
	private final Clock clock;

	@Override
	@Transactional
	public void confirm(Command command) {
		if (!confirmations.recordPaymentSucceeded(command.eventId())) {
			return;
		}
		var booking = confirmations.lockBooking(command.bookingUuid()).orElse(null);
		var now = LocalDateTime.now(clock);
		if (booking == null) {
			confirmations.appendConfirmFailed(command.bookingUuid(), command.paymentUuid(), FailureReason.NOT_PAYABLE, now);
			return;
		}
		if (command.paymentUuid().equals(booking.getConfirmedPaymentUuid())) {
			return;
		}
		if (booking.getStatus() == BookingStatus.CONFIRMED) {
			confirmations.appendConfirmFailed(command.bookingUuid(), command.paymentUuid(), FailureReason.DUPLICATE, now);
			return;
		}
		var pending = booking.getStatus() == BookingStatus.PENDING_PAYMENT;
		var late = !command.approvedAt().isBefore(booking.getExpiresAt());
		if (pending && late) {
			expire(booking, now);
		}
		if (!pending || late || !booking.matchesTotalPrice(command.amount())) {
			confirmations.appendConfirmFailed(command.bookingUuid(), command.paymentUuid(), FailureReason.NOT_PAYABLE, now);
			return;
		}
		booking.confirm(command.paymentUuid(), command.approvedAt());
		saveStatus(booking, "결제 승인");
		confirmations.appendConfirmed(booking, command.paymentUuid(), now);
	}

	private void expire(Booking booking, LocalDateTime now) {
		booking.cancel();
		saveStatus(booking, "결제 기한 만료");
		confirmations.releaseSeats(booking.getScheduleUuid(), booking.calculateHeadcount());
		confirmations.appendExpired(booking, now);
	}

	private void saveStatus(Booking booking, String reason) {
		bookings.save(booking);
		bookings.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			UpdateByType.SYSTEM, null, reason));
	}
}
