package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 예약 취소 요청(이용자·사찰). 사유는 상태 이력 changeReason에 그대로 남는다. (BK-13, BK-25)
public record CancelBookingRequest(
	@NotBlank(message = "취소 사유를 입력해주세요.")
	@Size(max = CancelBookingRequest.CANCEL_REASON_MAX_LENGTH,
		message = "취소 사유는 " + CancelBookingRequest.CANCEL_REASON_MAX_LENGTH + "자 이하로 입력해주세요.")
	String cancelReason
) {

	// DDL bookingStatusHistories.changeReason VARCHAR(255)
	static final int CANCEL_REASON_MAX_LENGTH = 255;
}
