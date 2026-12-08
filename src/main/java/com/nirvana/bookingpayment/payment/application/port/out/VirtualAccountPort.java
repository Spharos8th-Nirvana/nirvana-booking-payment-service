package com.nirvana.bookingpayment.payment.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

public interface VirtualAccountPort {

	void save(UUID paymentUuid, VirtualAccountDetails details, String encryptedSecret, LocalDateTime issuedAt);

	Optional<VirtualAccountDetails> find(UUID paymentUuid, UUID userUuid);

	Optional<PaymentTransaction> claimDepositReminder(LocalDateTime now, LocalDateTime dueBy);
}
