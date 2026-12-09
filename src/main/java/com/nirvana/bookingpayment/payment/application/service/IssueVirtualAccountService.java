package com.nirvana.bookingpayment.payment.application.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApprovalRejectedException;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountPort;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class IssueVirtualAccountService implements IssueVirtualAccountUseCase {

	private final StartCardApprovalService approvalStart;
	private final FinishCardApprovalService approvalFailure;
	private final FinishVirtualAccountIssuanceService issuance;
	private final ConfirmVirtualAccountPort gateway;
	private final VirtualAccountPort accounts;

	@Value("${payment.virtual-account.enabled:false}")
	private boolean enabled;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public Result issue(Command command) {
		if (!enabled) {
			throw new BusinessException(ErrorCode.PAYMENT_METHOD_UNAVAILABLE);
		}
		var paymentUuid = command.paymentUuid();
		var start = approvalStart.startVirtualAccount(paymentUuid, command.userUuid(), command.paymentKey(),
			command.orderId(), command.amount());
		var status = start.claimed() ? confirm(command) : start.status();
		var details = status == TransactionStatus.WAITING_DEPOSIT
			? accounts.find(paymentUuid, command.userUuid()).orElseThrow()
			: null;
		return new Result(paymentUuid, status, details);
	}

	private TransactionStatus confirm(Command command) {
		ConfirmVirtualAccountPort.IssuedAccount issued;
		try {
			issued = gateway.confirmVirtualAccount(command.paymentKey(), command.orderId(), command.amount());
		} catch (CardApprovalRejectedException rejected) {
			return approvalFailure.fail(command.paymentUuid(), rejected.code());
		} catch (RuntimeException unknown) {
			log.warn("Virtual account approval result is unknown: paymentUuid={}, errorType={}",
				command.paymentUuid(), unknown.getClass().getSimpleName());
			return approvalFailure.markUnknown(command.paymentUuid());
		}
		return issuance.finish(command.paymentUuid(), issued);
	}

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
	public Optional<VirtualAccountDetails> findIssuedAccount(UUID paymentUuid, UUID userUuid) {
		return accounts.find(paymentUuid, userUuid);
	}
}
