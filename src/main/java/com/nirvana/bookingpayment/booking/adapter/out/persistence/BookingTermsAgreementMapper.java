package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;

// 도메인 BookingTermsAgreement와 BookingTermsAgreementJpaEntity를 오간다. createdAt은 JPA Auditing이 채운다.
@Component
public class BookingTermsAgreementMapper {

	public BookingTermsAgreement toDomain(BookingTermsAgreementJpaEntity entity) {
		return BookingTermsAgreement.builder()
			.id(entity.getId())
			.bookingId(entity.getBookingId())
			.bookingTermsId(entity.getBookingTermsId())
			.agreed(entity.isAgreed())
			.build();
	}

	public BookingTermsAgreementJpaEntity toJpaEntity(BookingTermsAgreement agreement) {
		return BookingTermsAgreementJpaEntity.builder()
			.id(agreement.getId())
			.bookingId(agreement.getBookingId())
			.bookingTermsId(agreement.getBookingTermsId())
			.agreed(agreement.isAgreed())
			.build();
	}
}
