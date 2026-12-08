package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;

public interface PublishPaymentEventPort {
	Optional<String> publish(String eventType, String bookingUuid, String payload);
}
