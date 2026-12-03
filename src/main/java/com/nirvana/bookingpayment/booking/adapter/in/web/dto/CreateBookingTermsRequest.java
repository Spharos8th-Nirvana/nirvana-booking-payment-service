package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// programUuid가 없으면 공통 약관, effectiveAt이 없으면 초안으로 등록한다. (BK-33)
public record CreateBookingTermsRequest(
	UUID programUuid,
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

	public CreateBookingTermsCommand toCommand(UUID createdBy) {
		return new CreateBookingTermsCommand(programUuid, code, title, content, version, required, effectiveAt,
			createdBy);
	}
}
