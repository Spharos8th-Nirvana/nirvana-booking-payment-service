package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.UUID;

public interface BookingRefundEventPort {
	boolean record(UUID eventId, String eventType);

	boolean closeTarget(UUID bookingUuid);
}
