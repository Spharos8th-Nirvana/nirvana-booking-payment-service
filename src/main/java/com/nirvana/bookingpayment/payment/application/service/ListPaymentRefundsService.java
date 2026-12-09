package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.GetPaymentDetailUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.LoadPaymentRefundsPort;
import com.nirvana.bookingpayment.payment.application.port.out.LoadPaymentRefundsPort.Refund;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListPaymentRefundsService implements ListPaymentRefundsUseCase {
	private final GetPaymentDetailUseCase payments;
	private final LoadPaymentRefundsPort refunds;
	private final Clock clock;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
	public Result list(UUID paymentUuid, UUID requesterUuid, boolean admin) {
		var payment = payments.getPayment(paymentUuid, requesterUuid, admin);
		var unknownCutoff = LocalDateTime.now(clock).minusMinutes(30);
		var items = refunds.findByPaymentUuid(payment.uuid()).stream()
			.map(refund -> new Item(refund.uuid(), refund.amount(), refund.type(), displayStatus(refund, unknownCutoff),
				refund.updatedAt()))
			.toList();
		return new Result(items);
	}

	private DisplayStatus displayStatus(Refund refund, LocalDateTime unknownCutoff) {
		return switch (refund.status()) {
			case REQUESTED, PROCESSING -> DisplayStatus.PROCESSING;
			case WAITING_ACCOUNT -> DisplayStatus.NEEDS_ACCOUNT;
			case SUCCEEDED -> DisplayStatus.COMPLETED;
			case UNKNOWN -> refund.updatedAt().isAfter(unknownCutoff)
				? DisplayStatus.PROCESSING : DisplayStatus.NEEDS_REVIEW;
			default -> DisplayStatus.NEEDS_REVIEW;
		};
	}
}
