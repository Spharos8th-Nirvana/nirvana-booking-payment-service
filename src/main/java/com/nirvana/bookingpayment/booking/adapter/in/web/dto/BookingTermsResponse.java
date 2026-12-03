package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

// 사용자에게 보여 줄 약관. 버전 번호는 노출하지 않는다. (BK-05)
public record BookingTermsResponse(
	UUID bookingTermsUuid,
	BookingTermsCode code,
	String title,
	String content,
	boolean required
) {

	public static BookingTermsResponse from(BookingTerms terms) {
		return new BookingTermsResponse(terms.getUuid(), terms.getCode(), terms.getTitle(), terms.getContent(),
			terms.isRequired());
	}
}
