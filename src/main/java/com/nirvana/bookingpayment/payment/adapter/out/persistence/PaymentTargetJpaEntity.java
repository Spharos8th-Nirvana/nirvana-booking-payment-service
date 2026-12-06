package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.PaymentTarget;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(catalog = "nirvana_payment", name = "paymentTargets")
class PaymentTargetJpaEntity {
	@Id
	@Column(length = 36, columnDefinition = "CHAR(36)")
	private String bookingUuid;

	@Column(nullable = false, length = 36, columnDefinition = "CHAR(36)")
	private String userUuid;

	@Column(nullable = false)
	private int amount;

	@Column(nullable = false)
	private LocalDateTime expiresAt;

	@Column(nullable = false, length = 150)
	private String orderName;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private PaymentTarget.Status status;

	protected PaymentTargetJpaEntity() {
	}

	PaymentTarget toDomain() {
		return new PaymentTarget(UUID.fromString(bookingUuid), UUID.fromString(userUuid), amount, expiresAt,
			orderName, status);
	}
}
