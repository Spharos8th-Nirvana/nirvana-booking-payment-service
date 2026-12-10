package com.nirvana.bookingpayment.payment.adapter.out.persistence.entity;

import com.nirvana.bookingpayment.payment.domain.enums.RefundType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;

@Entity
@Getter
@Table(catalog = "nirvana_payment", name = "refundDetails")
public class RefundDetailJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "paymentId", nullable = false)
	private PaymentTransactionJpaEntity original;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "refundTransactionId", nullable = false, unique = true)
	private PaymentTransactionJpaEntity refund;

	@Column(nullable = false, unique = true, length = 100)
	private String cancelRequestKey;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private RefundType type;

	private Integer appliedRefundRate;

	@Column(nullable = false)
	private int pgAttemptNo;

	@Column(length = 10)
	private String bankCode;

	@Column(name = "accountNumber", length = 255)
	private String encryptedAccountNumber;

	@Column(length = 60)
	private String holderName;

	protected RefundDetailJpaEntity() {
	}

	public RefundDetailJpaEntity(PaymentTransactionJpaEntity original, PaymentTransactionJpaEntity refund,
		String cancelRequestKey, RefundType type, Integer appliedRefundRate) {
		this.original = original;
		this.refund = refund;
		this.cancelRequestKey = cancelRequestKey;
		this.type = type;
		this.appliedRefundRate = appliedRefundRate;
	}

	public void setRefundAccount(String bankCode, String encryptedAccountNumber, String holderName) {
		if (this.encryptedAccountNumber != null) {
			pgAttemptNo++;
		}
		this.bankCode = bankCode;
		this.encryptedAccountNumber = encryptedAccountNumber;
		this.holderName = holderName;
	}

	// 환불 완료 30일 뒤 계좌번호와 예금주를 지운다. 은행 코드는 개인을 특정하지 않아 남긴다. (REF-08)
	public void eraseRefundAccount() {
		this.encryptedAccountNumber = null;
		this.holderName = null;
	}
}
