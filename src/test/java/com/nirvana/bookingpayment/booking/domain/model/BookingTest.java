package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 예약 상태 전이 규칙을 Spring·DB 없이 확인한다.
class BookingTest {

	private static final LocalDateTime PLACED_AT = LocalDateTime.of(2027, 1, 5, 1, 0, 0, 700_000_000);
	private static final LocalDateTime EXPIRES_AT = LocalDateTime.of(2027, 1, 5, 4, 0, 0);
	private static final int TOTAL_PRICE = 50_000;

	@Test
	void 새_예약은_결제대기이고_만료_시각은_신청_3시간_뒤를_초_단위로_자른_값이다() {
		Booking booking = placeBooking(2, 1);

		assertThat(booking.getId()).isNull();
		assertThat(booking.getVersion()).isNull();
		assertThat(booking.getUuid()).isNotNull();
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(booking.getExpiresAt()).isEqualTo(EXPIRES_AT);
		assertThat(booking.getConfirmedPaymentUuid()).isNull();
		assertThat(booking.calculateHeadcount()).isEqualTo(3);
	}

	@Test
	void 인원이_0명이면_예약을_만들_수_없다() {
		assertThatThrownBy(() -> placeBooking(0, 0)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 연락처는_하이픈을_빼고_숫자만_저장한다() {
		Booking booking = Booking.placeBuilder()
			.adultCount(1)
			.contactPhone("010-1234-5678")
			.placedAt(PLACED_AT)
			.build();

		assertThat(booking.getContactPhone()).isEqualTo("01012345678");
	}

	@Test
	void 기한_전_승인이면_확정하고_결제_UUID를_남긴다() {
		Booking booking = placeBooking(1, 0);
		UUID paymentUuid = UUID.randomUUID();

		booking.confirm(paymentUuid, EXPIRES_AT.minusSeconds(1));

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(booking.getConfirmedPaymentUuid()).isEqualTo(paymentUuid);
	}

	@Test
	void 승인_시각이_만료_시각과_같거나_뒤면_BOOKING_PAYMENT_EXPIRED로_거절한다() {
		Booking booking = placeBooking(1, 0);

		assertErrorCode(() -> booking.confirm(UUID.randomUUID(), EXPIRES_AT), ErrorCode.BOOKING_PAYMENT_EXPIRED);
		assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
		assertThat(booking.getConfirmedPaymentUuid()).isNull();
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = "PENDING_PAYMENT", mode = EnumSource.Mode.EXCLUDE)
	void 결제대기가_아니면_확정과_결제를_BOOKING_NOT_PENDING_PAYMENT로_거절한다(BookingStatus status) {
		Booking booking = restoreBooking(status);

		assertErrorCode(() -> booking.confirm(UUID.randomUUID(), PLACED_AT), ErrorCode.BOOKING_NOT_PENDING_PAYMENT);
		assertErrorCode(() -> booking.validatePayable(PLACED_AT), ErrorCode.BOOKING_NOT_PENDING_PAYMENT);
		assertThat(booking.getStatus()).isEqualTo(status);
	}

	@Test
	void 결제대기는_만료_시각부터_기한이_지난_예약이고_1초_전에는_아니다() {
		Booking booking = placeBooking(1, 0);

		assertThat(booking.isPaymentOverdue(EXPIRES_AT)).isTrue();
		assertThat(booking.isPaymentOverdue(EXPIRES_AT.minusSeconds(1))).isFalse();
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = "PENDING_PAYMENT", mode = EnumSource.Mode.EXCLUDE)
	void 결제대기가_아니면_기한이_지나도_만료_대상이_아니다(BookingStatus status) {
		assertThat(restoreBooking(status).isPaymentOverdue(EXPIRES_AT.plusDays(1))).isFalse();
	}

	@Test
	void 결제_금액이_예약_금액과_같은지_확인한다() {
		Booking booking = placeBooking(1, 0);

		assertThat(booking.matchesTotalPrice(TOTAL_PRICE)).isTrue();
		assertThat(booking.matchesTotalPrice(TOTAL_PRICE - 1)).isFalse();
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = {"PENDING_PAYMENT", "CONFIRMED"})
	void 결제대기나_확정이면_취소할_수_있다(BookingStatus status) {
		Booking booking = restoreBooking(status);

		booking.cancel();

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELED);
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = {"COMPLETED", "CANCELED", "NOSHOW"})
	void 취소_이용완료_노쇼면_BOOKING_NOT_CANCELABLE로_거절한다(BookingStatus status) {
		Booking booking = restoreBooking(status);

		assertErrorCode(booking::cancel, ErrorCode.BOOKING_NOT_CANCELABLE);
		assertThat(booking.getStatus()).isEqualTo(status);
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = {"PENDING_PAYMENT", "CONFIRMED"})
	void 결제대기나_확정이면_취소_가능한_예약이다(BookingStatus status) {
		assertThat(restoreBooking(status).isCancelable()).isTrue();
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = {"COMPLETED", "CANCELED", "NOSHOW"})
	void 이용완료_취소_노쇼면_취소_가능한_예약이_아니다(BookingStatus status) {
		assertThat(restoreBooking(status).isCancelable()).isFalse();
	}

	@Test
	void 확정이면_이용완료로_바꾼다() {
		Booking booking = restoreBooking(BookingStatus.CONFIRMED);

		booking.complete();

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
	}

	@Test
	void 확정이면_노쇼로_바꾼다() {
		Booking booking = restoreBooking(BookingStatus.CONFIRMED);

		booking.markNoShow();

		assertThat(booking.getStatus()).isEqualTo(BookingStatus.NOSHOW);
	}

	@ParameterizedTest
	@EnumSource(value = BookingStatus.class, names = "CONFIRMED", mode = EnumSource.Mode.EXCLUDE)
	void 확정이_아니면_이용완료와_노쇼를_BOOKING_NOT_CONFIRMED로_거절한다(BookingStatus status) {
		Booking booking = restoreBooking(status);

		assertErrorCode(booking::complete, ErrorCode.BOOKING_NOT_CONFIRMED);
		assertErrorCode(booking::markNoShow, ErrorCode.BOOKING_NOT_CONFIRMED);
		assertThat(booking.getStatus()).isEqualTo(status);
	}

	@Test
	void 같은_회차와_인원이면_같은_요청이다() {
		Booking booking = placeBooking(2, 1);

		booking.validateSameRequest(booking.getScheduleUuid(), 2, 1);
	}

	@Test
	void 회차나_인원이_다르면_BOOKING_IDEMPOTENCY_KEY_REUSED로_거절한다() {
		Booking booking = placeBooking(2, 1);

		assertErrorCode(() -> booking.validateSameRequest(UUID.randomUUID(), 2, 1),
			ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
		assertErrorCode(() -> booking.validateSameRequest(booking.getScheduleUuid(), 1, 1),
			ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
		assertErrorCode(() -> booking.validateSameRequest(booking.getScheduleUuid(), 2, 0),
			ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED);
	}

	@ParameterizedTest
	@CsvSource({"33333, 100, 33333", "33333, 50, 16666", "33333, 30, 9999", "33333, 0, 0"})
	void 환불_금액은_예약_금액에_환불률을_곱하고_원_미만은_버린다(int totalPrice, int refundRate, int refundAmount) {
		Booking booking = Booking.builder().totalPrice(totalPrice).status(BookingStatus.CONFIRMED).build();

		assertThat(booking.calculateRefundAmount(refundRate)).isEqualTo(refundAmount);
	}

	@Test
	void 큰_금액도_넘치지_않게_계산한다() {
		Booking booking = Booking.builder().totalPrice(Integer.MAX_VALUE).status(BookingStatus.CONFIRMED).build();

		assertThat(booking.calculateRefundAmount(100)).isEqualTo(Integer.MAX_VALUE);
	}

	private void assertErrorCode(Runnable action, ErrorCode errorCode) {
		assertThatThrownBy(action::run)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(errorCode);
	}

	private Booking placeBooking(int adultCount, int youthCount) {
		return Booking.placeBuilder()
			.bookingNumber("B20270105-0001")
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("템플스테이")
			.adultCount(adultCount)
			.youthCount(youthCount)
			.totalPrice(TOTAL_PRICE)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key-1")
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(PLACED_AT)
			.build();
	}

	private Booking restoreBooking(BookingStatus status) {
		return Booking.builder()
			.id(1L)
			.uuid(UUID.randomUUID())
			.adultCount(1)
			.totalPrice(TOTAL_PRICE)
			.status(status)
			.expiresAt(EXPIRES_AT)
			.version(0)
			.build();
	}
}
