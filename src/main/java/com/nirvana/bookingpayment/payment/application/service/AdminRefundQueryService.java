package com.nirvana.bookingpayment.payment.application.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.AdminRefundQueryPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "paymentTransactionManager", readOnly = true)
class AdminRefundQueryService implements AdminRefundQueryUseCase {
	private final AdminRefundQueryPort refunds;

	@Override
	public RefundPage list(Search search) {
		return refunds.findFailedOrUnknown(search);
	}

	@Override
	public Refund detail(UUID refundUuid) {
		return refunds.find(refundUuid).orElseThrow(() -> new BusinessException(ErrorCode.REFUND_NOT_FOUND));
	}
}
