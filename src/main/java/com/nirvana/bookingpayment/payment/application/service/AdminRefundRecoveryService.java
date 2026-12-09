package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundRecoveryUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ReconcileCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase.Command;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase.Outcome;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class AdminRefundRecoveryService implements AdminRefundRecoveryUseCase {
	private final AdminRefundQueryUseCase queries;
	private final ReconcileCardRefundUseCase reconciliation;
	private final RequestCardRefundUseCase requests;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public Reconciliation reconcile(UUID refundUuid) {
		var refund = queries.detail(refundUuid);
		if (refund.status() == TransactionStatus.UNKNOWN) {
			reconciliation.reconcileUnknown(refundUuid);
			refund = queries.detail(refundUuid);
		}
		return new Reconciliation(refund.refundUuid(), refund.status(), refund.failureCode(), refund.updatedAt());
	}

	@Override
	@Transactional("paymentTransactionManager")
	public RetryReceipt retry(UUID refundUuid) {
		var failed = queries.detail(refundUuid);
		if (failed.status() != TransactionStatus.FAILED) {
			throw new BusinessException(ErrorCode.REFUND_STATUS_CONFLICT);
		}
		var result = requests.requestForBooking(failed.bookingUuid(),
			new Command(failed.paymentUuid(), failed.amount(), failed.type(), "RETRY:" + refundUuid,
				failed.appliedRefundRate()));
		if (result.outcome() != Outcome.ACCEPTED && result.outcome() != Outcome.ALREADY_ACCEPTED) {
			throw new BusinessException(ErrorCode.REFUND_STATUS_CONFLICT);
		}
		return new RetryReceipt(result.refundUuid(), TransactionStatus.REQUESTED);
	}
}
