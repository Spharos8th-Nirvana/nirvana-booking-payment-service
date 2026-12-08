package com.nirvana.bookingpayment.payment.application.port.in;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public interface IssueVirtualAccountUseCase {

	Result issue(Command command);

	Optional<VirtualAccountDetails> findIssuedAccount(UUID paymentUuid, UUID userUuid);

	record Command(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId, int amount) {
	}

	record Result(UUID paymentUuid, TransactionStatus status, VirtualAccountDetails virtualAccount) {
	}
}
