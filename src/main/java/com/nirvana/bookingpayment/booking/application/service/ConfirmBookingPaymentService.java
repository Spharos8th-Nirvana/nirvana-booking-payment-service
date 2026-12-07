package com.nirvana.bookingpayment.booking.application.service;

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
	private final SeatHoldReleaser seatHoldReleaser;

	@Override
	@Transactional
	public void confirm(Command command) {
		if (!confirmations.recordPaymentSucceeded(command.eventId())) {
			return;
		}
		var booking = confirmations.lockBooking(command.bookingUuid()).orElse(null);
		if (booking == null) {
			confirmations.appendConfirmFailed(command.bookingUuid(), command.paymentUuid(), FailureReason.NOT_PAYABLE);
			return;
		}
		if (command.paymentUuid().equals(booking.getConfirmedPaymentUuid())) {
			return;
		}
		if (booking.getStatus() == BookingStatus.CONFIRMED) {
			confirmations.appendConfirmFailed(command.bookingUuid(), command.paymentUuid(), FailureReason.DUPLICATE);
			return;
		}
		var pending = booking.getStatus() == BookingStatus.PENDING_PAYMENT;
		var late = !command.approvedAt().isBefore(booking.getExpiresAt());
		if (pending && late) {
			expire(booking);
		}
		if (!pending || late || !booking.matchesTotalPrice(command.amount())) {
			confirmations.appendConfirmFailed(command.bookingUuid(), command.paymentUuid(), FailureReason.NOT_PAYABLE);
			return;
		}
		booking.confirm(command.paymentUuid(), command.approvedAt());
		saveStatus(booking, "결제 승인");
		confirmations.appendConfirmed(booking, command.paymentUuid());
	}

	private void expire(Booking booking) {
		booking.cancel();
		saveStatus(booking, "결제 기한 만료");
		confirmations.releaseSeats(booking.getScheduleUuid(), booking.calculateHeadcount());
		seatHoldReleaser.releaseAfterCommit(booking.getScheduleUuid(), booking.calculateHeadcount());
		confirmations.appendExpired(booking);
	}

	private void saveStatus(Booking booking, String reason) {
		bookings.save(booking);
		bookings.saveStatusHistory(BookingStatusHistory.record(booking.getId(), booking.getStatus(),
			UpdateByType.SYSTEM, null, reason));
	}
}
