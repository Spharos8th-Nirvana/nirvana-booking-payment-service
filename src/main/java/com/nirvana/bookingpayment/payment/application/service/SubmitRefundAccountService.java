package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.SubmitRefundAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.RefundAccountPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class SubmitRefundAccountService implements SubmitRefundAccountUseCase {

	private final RefundAccountPort refunds;
	private final VirtualAccountSecretEncryption encryption;

	@Override
	@Transactional("paymentTransactionManager")
	public void submit(UUID paymentUuid, UUID refundUuid, UUID userUuid, String bankCode, String accountNumber,
		String holderName) {
		if (!encryption.isConfigured()) {
			throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
		}
		refunds.submit(paymentUuid, refundUuid, userUuid, bankCode, encryption.encrypt(accountNumber), holderName.strip());
	}
}
