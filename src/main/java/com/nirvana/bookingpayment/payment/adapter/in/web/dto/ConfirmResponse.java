package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

public record ConfirmResponse(UUID paymentUuid, TransactionStatus status,
	@JsonInclude(JsonInclude.Include.NON_NULL) VirtualAccountDetails virtualAccount) {
}
