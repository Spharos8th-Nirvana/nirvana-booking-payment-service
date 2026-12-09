package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.out.LoadPaymentRefundsPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentRefundHistoryPersistenceAdapter implements LoadPaymentRefundsPort {
	private final RefundDetailJpaRepository refunds;

	@Override
	public List<Refund> findByPaymentUuid(UUID paymentUuid) {
		return refunds.findHistory(paymentUuid.toString()).stream()
			.map(row -> new Refund(UUID.fromString(row.getRefundUuid()), row.getAmount(), row.getType(),
				row.getStatus(), row.getUpdatedAt()))
			.toList();
	}
}
