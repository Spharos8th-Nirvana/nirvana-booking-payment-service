package com.nirvana.bookingpayment.global.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

	// 공통
	VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "입력값을 확인해주세요."),
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
	INVALID_INTERNAL_TOKEN(HttpStatus.UNAUTHORIZED, "게이트웨이를 거치지 않은 요청입니다."), // AUTH-36
	FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "허용하지 않는 메서드입니다."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다."),

	// 예약
	BOOKING_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."), // BK-09, 11, 13
	BOOKING_ACCESS_DENIED(HttpStatus.FORBIDDEN, "이 예약에 접근할 권한이 없습니다."), // BK-11, 14, 22, 24
	SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "일정을 찾을 수 없습니다."), // BK-07, 24
	SCHEDULE_NOT_BOOKABLE(HttpStatus.CONFLICT, "지금은 예약할 수 없는 일정입니다."), // BK-02, 07
	SCHEDULE_SEATS_INSUFFICIENT(HttpStatus.CONFLICT, "잔여 인원이 부족합니다."), // BK-02, 07, 34
	SCHEDULE_LOCK_FAILED(HttpStatus.CONFLICT, "예약 요청이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해주세요."), // BK-07
	DUPLICATE_PENDING_BOOKING(HttpStatus.CONFLICT, "같은 일정에 결제를 기다리는 예약이 이미 있습니다."), // BK-08
	BOOKING_POLICY_UNAVAILABLE(HttpStatus.CONFLICT, "취소·환불 규정을 확인할 수 없습니다. 잠시 후 다시 시도해주세요."), // BK-07, 32
	PARTICIPANT_GENDER_REQUIRED(HttpStatus.BAD_REQUEST, "숙박형 체험은 참가자 성별을 입력해주세요."), // BK-04
	PARTICIPANT_TYPE_NOT_CHANGEABLE(HttpStatus.BAD_REQUEST, "성인·청소년 구분은 바꿀 수 없습니다. 취소 후 다시 예약해주세요."), // BK-14
	TERMS_NOT_FOUND(HttpStatus.NOT_FOUND, "약관을 찾을 수 없습니다."), // BK-05, 33
	REQUIRED_TERMS_NOT_AGREED(HttpStatus.BAD_REQUEST, "필수 약관에 동의해주세요."), // BK-05, 07
	TERMS_NOT_MODIFIABLE(HttpStatus.CONFLICT, "적용이 시작된 약관은 수정할 수 없습니다."), // BK-33
	BOOKING_NOT_PENDING_PAYMENT(HttpStatus.CONFLICT, "결제대기 상태의 예약만 결제할 수 있습니다."), // BK-12
	BOOKING_PAYMENT_EXPIRED(HttpStatus.CONFLICT, "결제 기한이 지난 예약입니다."), // BK-12
	BOOKING_NOT_CANCELABLE(HttpStatus.CONFLICT, "결제대기나 예약확정 상태의 예약만 취소할 수 있습니다."), // BK-13, 25
	BOOKING_NOT_MODIFIABLE(HttpStatus.CONFLICT, "결제대기나 예약확정 상태의 예약만 수정할 수 있습니다."), // BK-14
	BOOKING_MODIFY_DEADLINE_PASSED(HttpStatus.CONFLICT, "예약을 수정할 수 있는 기한이 지났습니다."), // BK-14
	BOOKING_NOT_CONFIRMED(HttpStatus.CONFLICT, "예약확정 상태의 예약만 처리할 수 있습니다."), // BK-27, 28
	SCHEDULE_NOT_ENDED(HttpStatus.CONFLICT, "체험이 끝난 뒤에 이용완료 처리할 수 있습니다."), // BK-27
	SCHEDULE_NOT_STARTED(HttpStatus.CONFLICT, "체험이 시작된 뒤에 노쇼 처리할 수 있습니다."), // BK-28
	BOOKING_NOT_CORRECTABLE(HttpStatus.CONFLICT, "이용완료나 노쇼 예약은 상태를 보정할 수 없습니다."), // BK-34
	BOOKING_IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "같은 요청 키로 다른 예약을 신청할 수 없습니다."), // BK-07
	OPERATOR_PERMISSION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "권한을 확인할 수 없습니다. 잠시 후 다시 시도해주세요."), // BK-27, MEM-INT-07

	// 결제
	PAYMENT_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "결제 대상 예약을 찾을 수 없습니다."),
	PAYMENT_TARGET_NOT_READY(HttpStatus.CONFLICT, "결제 준비 중입니다. 잠시 후 다시 시도해 주세요."),
	BOOKING_NOT_PAYABLE(HttpStatus.CONFLICT, "지금은 결제할 수 없는 예약입니다."),
	PAYMENT_METHOD_MISMATCH(HttpStatus.CONFLICT, "처음 선택한 결제 수단을 사용해주세요."),
	PAYMENT_METHOD_UNAVAILABLE(HttpStatus.CONFLICT, "현재 사용할 수 없는 결제 수단입니다."),
	PAYMENT_ALREADY_IN_PROGRESS(HttpStatus.CONFLICT, "이미 진행 중이거나 완료된 결제가 있습니다."),
	IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "같은 요청 키에 다른 결제 정보가 사용되었습니다."),
	PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "결제 거래를 찾을 수 없습니다."),
	PAYMENT_ORDER_MISMATCH(HttpStatus.BAD_REQUEST, "결제 주문번호가 일치하지 않습니다."),
	PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "결제 금액이 일치하지 않습니다."),
	PAYMENT_STATUS_CONFLICT(HttpStatus.CONFLICT, "현재 상태에서 결제를 승인할 수 없습니다."),
	PAYMENT_EXPIRED(HttpStatus.CONFLICT, "결제 기한이 지났습니다."),
	REFUND_NOT_FOUND(HttpStatus.NOT_FOUND, "환불 거래를 찾을 수 없습니다."),
	REFUND_STATUS_CONFLICT(HttpStatus.CONFLICT, "현재 상태에서 요청한 환불 작업을 처리할 수 없습니다."),
	PG_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "결제사 조회가 지연되고 있습니다. 잠시 후 다시 시도해 주세요.");

	private final HttpStatus status;
	private final String message;

	// 응답의 error.code는 상수 이름을 그대로 써서 UPPER_SNAKE_CASE를 보장한다.
	public String getCode() {
		return name();
	}
}
