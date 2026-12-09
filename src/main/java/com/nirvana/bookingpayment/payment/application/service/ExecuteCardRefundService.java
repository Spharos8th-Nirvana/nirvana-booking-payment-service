package com.nirvana.bookingpayment.payment.application.service;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.payment.application.port.in.ExecuteCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.CancelCardPaymentPort.CardCancellationRejectedException;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
class ExecuteCardRefundService implements ExecuteCardRefundUseCase {

	private final CardRefundExecutionPort refunds;
	private final CancelCardPaymentPort gateway;
	private final TransactionTemplate transaction;

	ExecuteCardRefundService(CardRefundExecutionPort refunds, CancelCardPaymentPort gateway,
		@Qualifier("paymentTransactionManager") PlatformTransactionManager transactionManager) {
		this.refunds = refunds;
		this.gateway = gateway;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public void executeNext() {
		Optional<Work> claimed = transaction.execute(status -> refunds.claimNext());
		if (claimed != null) {
			claimed.ifPresent(this::cancel);
		}
	}

	private void cancel(Work work) {
		CancelCardPaymentPort.CardCancellation result;
		try {
			result = gateway.cancel(work.paymentKey(), work.cancellationReason(), work.amount(), work.idempotencyKey());
		} catch (CardCancellationRejectedException exception) {
			transaction.executeWithoutResult(status -> refunds.markFailed(work.refundUuid(), exception.code()));
			return;
		} catch (RuntimeException exception) {
			log.warn("Card refund outcome needs reconciliation: refundUuid={}, errorType={}",
				work.refundUuid(), exception.getClass().getSimpleName());
			transaction.executeWithoutResult(status -> refunds.markUnknown(work.refundUuid()));
			return;
		}
		transaction.executeWithoutResult(status -> refunds.complete(work.refundUuid(), result.transactionKey()));
	}
}
