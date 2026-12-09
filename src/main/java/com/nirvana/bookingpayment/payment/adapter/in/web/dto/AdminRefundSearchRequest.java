package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;

import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.Search;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record AdminRefundSearchRequest(FailureStatus status, @Min(0) Integer page, @Min(1) @Max(100) Integer size,
	@DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime from, @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime to) {

	public enum FailureStatus {
		FAILED, UNKNOWN
	}

	@AssertTrue(message = "from은 to보다 이전이어야 합니다.")
	public boolean isDateRangeValid() {
		return from == null || to == null || from.isBefore(to);
	}

	public Search toSearch() {
		return new Search(status == null ? null : TransactionStatus.valueOf(status.name()),
			page == null ? 0 : page, size == null ? 20 : size, utc(from), utc(to));
	}

	private static LocalDateTime utc(OffsetDateTime value) {
		return value == null ? null : LocalDateTime.ofInstant(value.toInstant(), ZoneOffset.UTC);
	}
}
