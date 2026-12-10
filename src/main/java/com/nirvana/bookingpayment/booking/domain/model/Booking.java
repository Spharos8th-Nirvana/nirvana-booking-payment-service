package com.nirvana.bookingpayment.booking.domain.model;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.Builder;
import lombok.Getter;

// 예약. 결제대기 → 확정 → 이용완료·노쇼, 결제대기·확정 → 취소 전이 규칙을 가진다. (BK-07, BK-13, BK-25, BK-27, BK-28, BK-41)
// 참가자·상태 이력은 bookingId로 따로 저장한다.
@Getter
public class Booking {

	private static final Duration PAYMENT_DEADLINE = Duration.ofHours(3);
	private static final int MIN_HEADCOUNT = 1;
	private static final String PHONE_SEPARATOR = "-";
	private static final int PERCENT = 100;

	private final Long id;
	private final UUID uuid;
	private final String bookingNumber;
	private final UUID scheduleUuid;
	private final UUID userUuid;
	private final UUID programUuid;
	private final UUID templeUuid;
	private final String programTitle;
	private final int adultCount;
	private final int youthCount;
	private final int totalPrice;
	private BookingStatus status;
	private final String contactName;
	private final String contactPhone;
	private final Integer contactAge;
	private final Gender contactGender;
	private final ParticipantType contactType;
	private final String contactCountryCode;
	private final String contactRegion;
	private final String contactEmail;
	private final String requestNote;
	private final LocalDateTime expiresAt;
	private final String idempotencyKey;
	private final UUID policySetUuid;
	private UUID confirmedPaymentUuid;
	private final String refundPolicySnapshot;
	private final Integer version;

	// 저장된 값으로 되살릴 때 쓴다. 새 예약은 placeBuilder()로 만든다.
	@Builder
	private Booking(Long id, UUID uuid, String bookingNumber, UUID scheduleUuid, UUID userUuid, UUID programUuid,
		UUID templeUuid, String programTitle, int adultCount, int youthCount, int totalPrice, BookingStatus status,
		String contactName, String contactPhone, Integer contactAge, Gender contactGender, ParticipantType contactType,
		String contactCountryCode, String contactRegion, String contactEmail, String requestNote,
		LocalDateTime expiresAt, String idempotencyKey, UUID policySetUuid, UUID confirmedPaymentUuid,
		String refundPolicySnapshot, Integer version) {
		this.id = id;
		this.uuid = uuid;
		this.bookingNumber = bookingNumber;
		this.scheduleUuid = scheduleUuid;
		this.userUuid = userUuid;
		this.programUuid = programUuid;
		this.templeUuid = templeUuid;
		this.programTitle = programTitle;
		this.adultCount = adultCount;
		this.youthCount = youthCount;
		this.totalPrice = totalPrice;
		this.status = status;
		this.contactName = contactName;
		this.contactPhone = contactPhone;
		this.contactAge = contactAge;
		this.contactGender = contactGender;
		this.contactType = contactType;
		this.contactCountryCode = contactCountryCode;
		this.contactRegion = contactRegion;
		this.contactEmail = contactEmail;
		this.requestNote = requestNote;
		this.expiresAt = expiresAt;
		this.idempotencyKey = idempotencyKey;
		this.policySetUuid = policySetUuid;
		this.confirmedPaymentUuid = confirmedPaymentUuid;
		this.refundPolicySnapshot = refundPolicySnapshot;
		this.version = version;
	}

	// 새 예약을 결제대기로 만든다. 만료는 신청 + 3시간을 초 단위로 자르고, 연락처는 숫자만 둔다. (BK-03, BK-07 ②)
	@Builder(builderMethodName = "placeBuilder", builderClassName = "PlaceBuilder")
	private static Booking place(String bookingNumber, UUID scheduleUuid, UUID userUuid, UUID programUuid,
		UUID templeUuid, String programTitle, int adultCount, int youthCount, int totalPrice, String contactName,
		String contactPhone, Integer contactAge, Gender contactGender, ParticipantType contactType,
		String contactCountryCode, String contactRegion, String contactEmail, String requestNote,
		String idempotencyKey, UUID policySetUuid, String refundPolicySnapshot, LocalDateTime placedAt) {
		if (adultCount + youthCount < MIN_HEADCOUNT) {
			throw new IllegalArgumentException("headcount must be at least " + MIN_HEADCOUNT);
		}
		LocalDateTime expiresAt = placedAt.plus(PAYMENT_DEADLINE).truncatedTo(ChronoUnit.SECONDS);
		return new Booking(null, UUID.randomUUID(), bookingNumber, scheduleUuid, userUuid, programUuid, templeUuid,
			programTitle, adultCount, youthCount, totalPrice, BookingStatus.PENDING_PAYMENT, contactName,
			contactPhone.replace(PHONE_SEPARATOR, ""), contactAge, contactGender, contactType, contactCountryCode,
			contactRegion, contactEmail, requestNote, expiresAt, idempotencyKey, policySetUuid, null, refundPolicySnapshot, null);
	}

	// 같은 멱등키 재요청은 회차와 인원이 처음 요청과 같아야 기존 예약을 돌려준다. (BK-07)
	public void validateSameRequest(UUID scheduleUuid, int adultCount, int youthCount) {
		if (!this.scheduleUuid.equals(scheduleUuid) || this.adultCount != adultCount
			|| this.youthCount != youthCount) {
			throw new BusinessException(ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
		}
	}

	// 좌석 차감·반환에 쓰는 총 인원이다. (BK-07, BK-13)
	public int calculateHeadcount() {
		return adultCount + youthCount;
	}

	// 예약 금액에 환불률(%)을 곱한 환불 금액이다. 원 미만은 버려 결제 금액보다 많이 돌려주지 않는다. (BK-13)
	public int calculateRefundAmount(int refundRate) {
		return Math.toIntExact((long)totalPrice * refundRate / PERCENT);
	}

	// 결제대기이고 기한 전이어야 결제할 수 있다. 기한은 연장하지 않는다. (BK-12)
	public void validatePayable(LocalDateTime at) {
		if (status != BookingStatus.PENDING_PAYMENT) {
			throw new BusinessException(ErrorCode.BOOKING_NOT_PENDING_PAYMENT);
		}
		if (!at.isBefore(expiresAt)) {
			throw new BusinessException(ErrorCode.BOOKING_PAYMENT_EXPIRED);
		}
	}

	// 결제대기인데 기한이 지났는지 본다. 기한 시각부터는 결제할 수 없으므로 만료 대상이다. (BK-42)
	public boolean isPaymentOverdue(LocalDateTime at) {
		return status == BookingStatus.PENDING_PAYMENT && !at.isBefore(expiresAt);
	}

	// 결제 금액이 예약 금액과 같은지 본다. 다르면 확정하지 않는다. (BK-41 ②)
	public boolean matchesTotalPrice(int paidAmount) {
		return totalPrice == paidAmount;
	}

	// PG 승인·입금 시각이 기한 전인 결제대기 예약만 확정한다. 서버가 받은 시각이 아니다. (BK-41 ①③)
	public void confirm(UUID paymentUuid, LocalDateTime approvedAt) {
		validatePayable(approvedAt);
		status = BookingStatus.CONFIRMED;
		confirmedPaymentUuid = paymentUuid;
	}

	// 결제대기·확정만 취소한다. 사용자·사찰·기한 만료 취소가 같은 규칙이다. (BK-13, BK-25, BK-42)
	public void cancel() {
		if (!isCancelable()) {
			throw new BusinessException(ErrorCode.BOOKING_NOT_CANCELABLE);
		}
		status = BookingStatus.CANCELED;
	}

	// 상세 화면의 환불 규정 안내도 취소할 수 있는 예약에만 보여 준다. (BK-11)
	public boolean isCancelable() {
		return status == BookingStatus.PENDING_PAYMENT || status == BookingStatus.CONFIRMED;
	}

	// 확정만 이용완료로 바꾼다. 회차 종료 여부는 서비스에서 본다. (BK-27, BK-43)
	public void complete() {
		validateConfirmed();
		status = BookingStatus.COMPLETED;
	}

	// 확정만 노쇼로 바꾼다. 회차 시작 여부는 서비스에서 본다. (BK-28)
	public void markNoShow() {
		validateConfirmed();
		status = BookingStatus.NOSHOW;
	}

	private void validateConfirmed() {
		if (status != BookingStatus.CONFIRMED) {
			throw new BusinessException(ErrorCode.BOOKING_NOT_CONFIRMED);
		}
	}
}
