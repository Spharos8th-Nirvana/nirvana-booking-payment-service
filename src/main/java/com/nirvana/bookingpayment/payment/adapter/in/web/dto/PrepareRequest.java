package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;

import jakarta.validation.constraints.NotNull;

// 결제 시도 준비 요청. 금액·기한은 서버가 결제 대상에서 정한다. (PAY-01)
public record PrepareRequest(@NotNull PaymentMethod method) {
}
