package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.RefundAccountPort;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class RefundAccountPersistenceAdapter implements RefundAccountPort {

	private final PaymentTransactionJpaRepository transactions;
	private final RefundDetailJpaRepository details;

	@Override
	public void submit(UUID paymentUuid, UUID refundUuid, UUID userUuid, String bankCode, String encryptedAccountNumber,
		String holderName) {
		var refund = transactions.findLockedByUuidAndTransactionType(refundUuid.toString(), TransactionType.REFUND)
			.filter(row -> userUuid.equals(row.toDomain().userUuid()))
			.orElseThrow(() -> new BusinessException(ErrorCode.REFUND_NOT_FOUND));
		var detail = details.findRefundForNotification(refundUuid.toString())
			.filter(row -> paymentUuid.equals(row.getOriginal().toDomain().uuid()))
			.orElseThrow(() -> new BusinessException(ErrorCode.REFUND_NOT_FOUND));
		var payment = refund.toDomain();
		if (payment.method() != PaymentMethod.VIRTUAL_ACCOUNT || payment.status() != TransactionStatus.WAITING_ACCOUNT) {
			throw new BusinessException(ErrorCode.REFUND_STATUS_CONFLICT);
		}
		detail.setRefundAccount(bankCode, encryptedAccountNumber, holderName);
		refund.requestRefundWithAccount();
	}
}
