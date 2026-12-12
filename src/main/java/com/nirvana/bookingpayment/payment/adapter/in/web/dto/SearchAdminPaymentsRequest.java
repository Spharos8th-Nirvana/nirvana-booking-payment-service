package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import org.springframework.data.domain.PageRequest;
import org.springdoc.core.annotations.ParameterObject;

import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Search;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

@ParameterObject
public record SearchAdminPaymentsRequest(@Size(max = 64) String number, TransactionType type,
	TransactionStatus status, PaymentMethod method, Boolean needsReview, @Min(0) Integer page,
	@Min(1) @Max(100) Integer size) {

	public SearchAdminPaymentsRequest {
		number = number == null || number.isBlank() ? null : number.strip();
		page = page == null ? 0 : page;
		size = size == null ? 20 : size;
	}

	public Search toSearch() {
		return new Search(number, type, status, method, needsReview);
	}

	public PageRequest toPageRequest() {
		return PageRequest.of(page, size);
	}
}
