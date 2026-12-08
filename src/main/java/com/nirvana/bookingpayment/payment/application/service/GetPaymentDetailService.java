package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.GetPaymentDetailUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetPaymentDetailService implements GetPaymentDetailUseCase {

	private final PaymentTransactionPort payments;

	@Override
	@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
	public PaymentTransaction getPayment(UUID paymentUuid, UUID requesterUuid, boolean admin) {
		return payments.findPayment(paymentUuid)
			.filter(payment -> admin || payment.userUuid().equals(requesterUuid))
			.orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));
	}
}
