package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.RefundDetailJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.RefundDetailJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.Refund;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.RefundPage;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.Search;
import com.nirvana.bookingpayment.payment.application.port.out.AdminRefundQueryPort;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class AdminRefundQueryPersistenceAdapter implements AdminRefundQueryPort {
	private final RefundDetailJpaRepository refunds;

	@Override
	public RefundPage findFailedOrUnknown(Search search) {
		var statuses = search.status() == null ? List.of(TransactionStatus.FAILED, TransactionStatus.UNKNOWN)
			: List.of(search.status());
		var page = refunds.findForAdmin(statuses, search.from(), search.to(), PageRequest.of(search.page(), search.size()));
		return new RefundPage(page.getContent().stream().map(this::toRefund).toList(),
			page.getNumber(), page.getSize(), page.getTotalElements());
	}

	@Override
	public Optional<Refund> find(UUID refundUuid) {
		return refunds.findByRefundUuid(refundUuid.toString()).map(this::toRefund);
	}

	private Refund toRefund(RefundDetailJpaEntity detail) {
		var row = detail.getRefund();
		var refund = row.toDomain();
		return new Refund(refund.uuid(), detail.getOriginal().toDomain().uuid(), refund.bookingUuid(), refund.amount(),
			detail.getType(), refund.status(), row.getFailureCode(), row.getUpdatedAt(), detail.getAppliedRefundRate());
	}
}
