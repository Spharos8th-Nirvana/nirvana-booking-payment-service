package com.nirvana.bookingpayment.payment.application.service;

import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundPort.RefundRequest;
import com.nirvana.bookingpayment.payment.domain.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RequestCardRefundService implements RequestCardRefundUseCase {

	private final CardRefundPort refunds;

	@Override
	@Transactional
	public Result request(Command command) {
		if (command.paymentUuid() == null || command.type() == null || command.amount() < 0
			|| command.cancelRequestKey() == null || command.cancelRequestKey().isBlank()
			|| command.cancelRequestKey().length() > 100
			|| (command.appliedRefundRate() != null
				&& (command.appliedRefundRate() < 0 || command.appliedRefundRate() > 100))) {
			return rejected(Rejection.INVALID_REQUEST);
		}
		var original = refunds.lockOriginalPayment(command.paymentUuid()).orElse(null);
		if (original == null || original.status() != TransactionStatus.SUCCEEDED) {
			return rejected(Rejection.PAYMENT_NOT_SUCCEEDED);
		}
		if (original.method() != PaymentMethod.CARD) {
			return rejected(Rejection.PAYMENT_METHOD_UNSUPPORTED);
		}
		var existing = refunds.findByCancelRequestKey(command.cancelRequestKey()).orElse(null);
		if (existing != null) {
			return replay(command, existing);
		}
		if (command.amount() == 0) {
			return new Result(Outcome.NOT_REQUIRED, null, null);
		}
		if (command.amount() > original.amount() - refunds.sumReservedRefundAmount(original.uuid())) {
			return rejected(Rejection.REFUND_AMOUNT_EXCEEDED);
		}
		var refund = PaymentTransaction.requestRefund(original, command.amount());
		refunds.save(refund, new RefundRequest(refund.uuid(), original.uuid(), command.amount(), command.type(),
			command.cancelRequestKey(), command.appliedRefundRate()));
		return new Result(Outcome.ACCEPTED, refund.uuid(), null);
	}

	private Result replay(Command command, RefundRequest existing) {
		if (!existing.paymentUuid().equals(command.paymentUuid()) || existing.amount() != command.amount()
			|| existing.type() != command.type()
			|| !Objects.equals(existing.appliedRefundRate(), command.appliedRefundRate())) {
			return rejected(Rejection.IDEMPOTENCY_KEY_REUSED);
		}
		return new Result(Outcome.ALREADY_ACCEPTED, existing.refundUuid(), null);
	}

	private Result rejected(Rejection rejection) {
		return new Result(Outcome.REJECTED, null, rejection);
	}
}
