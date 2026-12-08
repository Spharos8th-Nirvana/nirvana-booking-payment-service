package com.nirvana.bookingpayment.payment.adapter.in.web.dto;

import java.util.UUID;

import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 카드 승인 결과. 승인 거절은 FAILED, 결과 불명은 UNKNOWN 상태로 200을 준다. (CARD-02~07)
public record ConfirmResponse(UUID paymentUuid, TransactionStatus status) {
}
