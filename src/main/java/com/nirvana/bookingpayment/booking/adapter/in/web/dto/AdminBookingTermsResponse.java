package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

// 관리자가 등록·수정한 약관 버전. (BK-33)
public record AdminBookingTermsResponse(
	UUID bookingTermsUuid,
	UUID programUuid,
	BookingTermsCode code,
	String title,
	String content,
	String version,
	boolean required,
	boolean active,
	LocalDateTime effectiveAt
) {

	public static AdminBookingTermsResponse from(BookingTerms terms) {
		return new AdminBookingTermsResponse(terms.getUuid(), terms.getProgramUuid(), terms.getCode(),
			terms.getTitle(), terms.getContent(), terms.getVersion(), terms.isRequired(), terms.isActive(),
			terms.getEffectiveAt());
	}
}
