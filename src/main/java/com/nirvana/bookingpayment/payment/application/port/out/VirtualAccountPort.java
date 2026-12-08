package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;

public interface VirtualAccountPort {

	void save(UUID paymentUuid, VirtualAccountDetails details, String encryptedSecret, LocalDateTime issuedAt);

	Optional<VirtualAccountDetails> find(UUID paymentUuid, UUID userUuid);
}
