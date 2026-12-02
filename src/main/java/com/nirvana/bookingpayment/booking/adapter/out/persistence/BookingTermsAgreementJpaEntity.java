package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import com.nirvana.bookingpayment.global.entity.BaseCreatedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

// bookingTermsAgreements 테이블 모양만 맡는다. 예약·약관은 JPA 관계 없이 id로 가리킨다(외래키는 DDL에 있다).
@Getter
@Entity
@Table(name = "bookingTermsAgreements")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookingTermsAgreementJpaEntity extends BaseCreatedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long bookingId;

	@Column(nullable = false, updatable = false)
	private Long bookingTermsId;

	@Column(nullable = false)
	private boolean agreed;

	@Builder(access = AccessLevel.PACKAGE)
	private BookingTermsAgreementJpaEntity(Long id, Long bookingId, Long bookingTermsId, boolean agreed) {
		this.id = id;
		this.bookingId = bookingId;
		this.bookingTermsId = bookingTermsId;
		this.agreed = agreed;
	}
}
