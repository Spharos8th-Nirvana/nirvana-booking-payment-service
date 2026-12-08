package com.nirvana.bookingpayment.payment.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

public interface CheckBookingPaymentStatusUseCase {

	BookingPaymentStatus check(UUID bookingUuid);

	enum Status {
		VALID_SUCCESS, IN_PROGRESS, NONE
	}

	record BookingPaymentStatus(Status status, UUID paymentUuid, LocalDateTime approvedAt) {

		public static BookingPaymentStatus none() {
			return new BookingPaymentStatus(Status.NONE, null, null);
		}
	}
}
