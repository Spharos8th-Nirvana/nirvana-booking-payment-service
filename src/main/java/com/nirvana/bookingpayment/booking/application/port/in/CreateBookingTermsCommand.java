package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

// programUuid가 NULL이면 공통 약관, effectiveAt이 NULL이면 초안이다. (BK-33)
public record CreateBookingTermsCommand(
	UUID programUuid,
	BookingTermsCode code,
	String title,
	String content,
	String version,
	boolean required,
	LocalDateTime effectiveAt,
	UUID createdBy
) {
}
