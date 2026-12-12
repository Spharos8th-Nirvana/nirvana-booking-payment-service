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
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
class ExecuteCardRefundService implements ExecuteCardRefundUseCase {

	static final String REFUND_ACCOUNT_UNREADABLE = "REFUND_ACCOUNT_UNREADABLE";

	private final CardRefundExecutionPort refunds;
	private final CancelCardPaymentPort gateway;
	private final TransactionTemplate transaction;
	private final VirtualAccountSecretEncryption encryption;

	ExecuteCardRefundService(CardRefundExecutionPort refunds, CancelCardPaymentPort gateway,
		@Qualifier("paymentTransactionManager") PlatformTransactionManager transactionManager,
		VirtualAccountSecretEncryption encryption) {
		this.refunds = refunds;
		this.gateway = gateway;
		this.transaction = new TransactionTemplate(transactionManager);
		this.encryption = encryption;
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
		CancelCardPaymentPort.RefundAccount account = null;
		if (work.account() != null) {
			account = refundAccount(work);
			if (account == null) {
				return;
			}
		}
		CancelCardPaymentPort.CardCancellation result;
		try {
			result = account == null
				? gateway.cancel(work.paymentKey(), work.cancellationReason(), work.amount(), work.idempotencyKey())
				: gateway.cancelVirtualAccount(work.paymentKey(), work.cancellationReason(), work.amount(),
					work.idempotencyKey(), account);
		} catch (CancelCardPaymentPort.RefundAccountRejectedException rejected) {
			transaction.executeWithoutResult(status -> refunds.requestAccountAgain(work.refundUuid(), rejected.code()));
			return;
		} catch (CancelCardPaymentPort.CardCancellationRejectedException rejected) {
			transaction.executeWithoutResult(status -> refunds.markFailed(work.refundUuid(), rejected.code()));
			return;
		} catch (RuntimeException exception) {
			log.warn("Refund outcome needs reconciliation: refundUuid={}, errorType={}",
				work.refundUuid(), exception.getClass().getSimpleName());
			transaction.executeWithoutResult(status -> refunds.markUnknown(work.refundUuid()));
			return;
		}
		transaction.executeWithoutResult(status -> refunds.complete(work.refundUuid(), result.transactionKey()));
	}

	// 토스를 부르기 전에 복호화한다. 읽을 수 없는 계좌는 다시 시도해도 읽을 수 없으므로 UNKNOWN으로 두지 않고
	// 계좌 재입력을 요청한다. 다시 입력한 계좌는 현재 키로 암호화되고 새 멱등 키로 실행된다. (#191)
	private CancelCardPaymentPort.RefundAccount refundAccount(Work work) {
		try {
			return new CancelCardPaymentPort.RefundAccount(work.account().bankCode(),
				encryption.decrypt(work.account().encryptedNumber()), work.account().holderName());
		} catch (IllegalStateException unreadable) {
			log.error("Refund account could not be decrypted; requesting the account again: step=REFUND_ACCOUNT_DECRYPT, refundUuid={}",
				work.refundUuid());
			transaction.executeWithoutResult(status -> refunds.requestAccountAgain(work.refundUuid(),
				REFUND_ACCOUNT_UNREADABLE));
			return null;
		}
	}
}
