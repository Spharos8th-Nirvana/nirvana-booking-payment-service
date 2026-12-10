package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface AdminPaymentBookingNumbers {
	Optional<UUID> findUuid(String bookingNumber);

	Map<UUID, String> findNumbers(Collection<UUID> bookingUuids);
}
