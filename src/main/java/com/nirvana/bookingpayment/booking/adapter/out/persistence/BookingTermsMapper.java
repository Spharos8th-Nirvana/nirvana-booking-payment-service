package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

// 도메인 BookingTerms와 BookingTermsJpaEntity를 오간다. 저장할 때 모든 컬럼을 덮어쓰므로 빠짐없이 옮긴다.
@Component
public class BookingTermsMapper {

	public BookingTerms toDomain(BookingTermsJpaEntity entity) {
		return BookingTerms.builder()
			.id(entity.getId())
			.uuid(entity.getUuid())
			.programUuid(entity.getProgramUuid())
			.code(entity.getCode())
			.title(entity.getTitle())
			.content(entity.getContent())
			.version(entity.getVersion())
			.required(entity.isRequired())
			.active(entity.isActive())
			.effectiveAt(entity.getEffectiveAt())
			.createdBy(entity.getCreatedBy())
			.updatedBy(entity.getUpdatedBy())
			.build();
	}

	public BookingTermsJpaEntity toJpaEntity(BookingTerms terms) {
		return BookingTermsJpaEntity.builder()
			.id(terms.getId())
			.uuid(terms.getUuid())
			.programUuid(terms.getProgramUuid())
			.code(terms.getCode())
			.title(terms.getTitle())
			.content(terms.getContent())
			.version(terms.getVersion())
			.required(terms.isRequired())
			.active(terms.isActive())
			.effectiveAt(terms.getEffectiveAt())
			.createdBy(terms.getCreatedBy())
			.updatedBy(terms.getUpdatedBy())
			.build();
	}
}
