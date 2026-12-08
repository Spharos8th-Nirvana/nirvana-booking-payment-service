package com.nirvana.bookingpayment.payment.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.ApproveCardPaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApprovalRejectedException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 느린 토스 호출 동안 DB 잠금을 쥐지 않으려고 tx1(검증·APPROVING) → 토스 호출 → tx2(결과 기록)로 나눈다.
@Slf4j
@Service
@RequiredArgsConstructor
class ApproveCardPaymentService implements ApproveCardPaymentUseCase {

	private final StartCardApprovalService approvalStart;
	private final FinishCardApprovalService approvalFinish;
	private final ConfirmCardPaymentPort gateway;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public Result approve(Command command) {
		var paymentUuid = command.paymentUuid();
		var start = approvalStart.start(paymentUuid, command.userUuid(), command.paymentKey(), command.orderId(),
			command.amount());
		if (!start.claimed()) {
			return new Result(paymentUuid, start.status());
		}

		CardApproval approval;
		try {
			approval = gateway.confirm(command.paymentKey(), command.orderId(), command.amount());
		} catch (CardApprovalRejectedException rejected) {
			return new Result(paymentUuid, approvalFinish.fail(paymentUuid, rejected.code()));
		} catch (RuntimeException unknown) {
			// 돈이 빠졌는지 모른다. UNKNOWN으로 두고 복구 작업이 토스 재조회로 확정한다.
			log.warn("Card approval result is unknown: paymentUuid={}, errorType={}",
				paymentUuid, unknown.getClass().getSimpleName());
			return new Result(paymentUuid, approvalFinish.markUnknown(paymentUuid));
		}
		return new Result(paymentUuid, approvalFinish.succeed(paymentUuid, approval));
	}
}
