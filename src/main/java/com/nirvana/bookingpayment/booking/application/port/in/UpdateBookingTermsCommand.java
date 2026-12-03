package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

// 프로그램(programUuid)은 바꿀 수 없어 받지 않는다. (BK-33)
public record UpdateBookingTermsCommand(
	UUID bookingTermsUuid,
	BookingTermsCode code,
	String title,
	String content,
	String version,
	boolean required,
	LocalDateTime effectiveAt,
	UUID updatedBy
) {
}
