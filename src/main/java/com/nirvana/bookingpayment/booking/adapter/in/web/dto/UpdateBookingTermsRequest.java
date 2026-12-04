package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 프로그램을 뺀 약관 값 전체를 바꾼다. (BK-33)
public record UpdateBookingTermsRequest(
	@NotNull
	BookingTermsCode code,
	@NotBlank
	@Size(max = BookingTermsLimits.TITLE_MAX)
	String title,
	@NotBlank
	@Size(max = BookingTermsLimits.CONTENT_MAX)
	String content,
	@NotBlank
	@Size(max = BookingTermsLimits.VERSION_MAX)
	String version,
	@NotNull
	Boolean required,
	LocalDateTime effectiveAt
) {

	public UpdateBookingTermsCommand toCommand(UUID bookingTermsUuid, UUID updatedBy) {
		return new UpdateBookingTermsCommand(bookingTermsUuid, code, title, content, version, required, effectiveAt,
			updatedBy);
	}
}
