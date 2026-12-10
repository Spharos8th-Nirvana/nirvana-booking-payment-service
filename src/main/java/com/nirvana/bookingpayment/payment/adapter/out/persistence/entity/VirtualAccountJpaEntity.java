package com.nirvana.bookingpayment.payment.adapter.out.persistence.entity;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.nirvana.bookingpayment.global.entity.BaseTimeEntity;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(catalog = "nirvana_payment", name = "virtualAccounts")
public class VirtualAccountJpaEntity extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 36, columnDefinition = "CHAR(36)")
	private String uuid;

	@Column(nullable = false, unique = true)
	private Long paymentId;

	@Column(nullable = false, length = 10)
	private String bankCode;

	@Column(nullable = false, length = 50)
	private String accountNumber;

	@Column(nullable = false, length = 100)
	private String depositorName;

	@Column(nullable = false)
	private LocalDateTime dueDate;

	@Column(nullable = false)
	private LocalDateTime issuedAt;

	@Column(length = 255)
	private String secret;

	@Column(length = 36, columnDefinition = "CHAR(36)")
	private String depositCheckToken;

	private LocalDateTime depositCheckAt;

	private LocalDateTime depositDueNotifiedAt;

	protected VirtualAccountJpaEntity() {
	}

	public VirtualAccountJpaEntity(Long paymentId, VirtualAccountDetails details, String encryptedSecret,
		LocalDateTime issuedAt) {
		this.uuid = UUID.randomUUID().toString();
		this.paymentId = paymentId;
		this.bankCode = details.bankCode();
		this.accountNumber = details.accountNumber();
		this.depositorName = details.holderName();
		this.dueDate = LocalDateTime.ofInstant(details.dueDate(), ZoneOffset.UTC);
		this.issuedAt = issuedAt;
		this.secret = encryptedSecret;
	}

	public VirtualAccountDetails toDetails() {
		return new VirtualAccountDetails(bankCode, accountNumber, depositorName, dueDate.toInstant(ZoneOffset.UTC));
	}

	public String encryptedSecret() {
		return secret;
	}

	public Long paymentId() {
		return paymentId;
	}

	public String depositCheckToken() {
		return depositCheckToken;
	}

	public void scheduleDepositCheck(String token, LocalDateTime nextCheckAt) {
		depositCheckToken = token;
		depositCheckAt = nextCheckAt;
	}

	public void markDepositDueNotified(LocalDateTime now) {
		depositDueNotifiedAt = now;
	}
}
