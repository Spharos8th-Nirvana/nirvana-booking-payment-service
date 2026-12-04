package com.nirvana.bookingpayment.payment.application.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class ConfirmCardApprovalService {

	private final StartCardApprovalService approvalStart;
	private final ConfirmCardPaymentPort gateway;

	@Transactional(propagation = Propagation.NEVER)
	public ApprovalResult confirm(UUID paymentUuid, UUID userUuid, String paymentKey, String orderId, int amount) {
		var start = approvalStart.start(paymentUuid, userUuid, paymentKey, orderId, amount);
		if (!start.callGateway()) {
			return new ApprovalResult(start.status(), Optional.empty());
		}
		try {
			var approved = gateway.confirm(paymentKey, orderId, amount);
			return new ApprovalResult(start.status(), Optional.of(approved));
		} catch (RestClientException | IllegalStateException exception) {
			log.warn("Card approval needs reconciliation: paymentUuid={}, errorType={}",
				paymentUuid, exception.getClass().getSimpleName());
			return new ApprovalResult(start.status(), Optional.empty());
		}
	}

	// A verified PG response can be applied separately with the booking in one DB transaction.
	record ApprovalResult(TransactionStatus storedStatus, Optional<CardApproval> verifiedApproval) {
	}
}
