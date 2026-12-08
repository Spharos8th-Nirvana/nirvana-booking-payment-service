package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// 토스 결제창 성공 URL로 받은 값. 서버 저장값과 대조한 뒤에만 토스로 보낸다. (CARD-02)
public record ConfirmRequest(@NotBlank @Size(max = 200) String paymentKey, @NotBlank @Size(max = 64) String orderId,
	@NotNull @Positive Integer amount) {
}
