package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.in.CancelBookingByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.CompleteBookingByOperatorUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.MarkBookingNoShowByOperatorUseCase;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthConfiguration;

// 운영자 사찰 측 취소·이용완료·노쇼 API의 계정 유형 검사, 요청 값 검증, 오류 응답을 확인한다. DB 연결이 필요 없다. (BK-25, BK-27, BK-28)
@ImportAutoConfiguration(InternalAuthConfiguration.class)
@WebMvcTest(controllers = OperatorBookingController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class OperatorBookingControllerWebMvcTest {

	private static final String URL = "/api/v1/bookings/{bookingUuid}/complete";
	private static final String NO_SHOW_URL = "/api/v1/bookings/{bookingUuid}/no-show";
	private static final String CANCEL_URL = "/api/v1/bookings/{bookingUuid}/operator-cancel";
	private static final String CANCEL_BODY = "{\"cancelReason\": \"사찰 사정\"}";
	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CompleteBookingByOperatorUseCase completeBookingByOperatorUseCase;
	@MockitoBean
	private CancelBookingByOperatorUseCase cancelBookingByOperatorUseCase;
	@MockitoBean
	private MarkBookingNoShowByOperatorUseCase markBookingNoShowByOperatorUseCase;

	@Test
	void 운영자가_이용완료하면_200이고_요청자가_처리자다() throws Exception {
		Booking booking = completedBooking();
		given(completeBookingByOperatorUseCase.completeBooking(booking.getUuid(), OPERATOR_UUID)).willReturn(booking);

		mockMvc.perform(withAccount(post(URL, booking.getUuid()), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.bookingUuid").value(booking.getUuid().toString()))
			.andExpect(jsonPath("$.data.bookingNumber").value("B20261101-0001"))
			.andExpect(jsonPath("$.data.status").value("COMPLETED"))
			.andExpect(jsonPath("$.error").doesNotExist());
	}

	@Test
	void 예약_UUID_형식이_틀리면_400이고_유스케이스를_부르지_않는다() throws Exception {
		mockMvc.perform(withAccount(post(URL, "not-a-uuid"), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		verifyNoInteractions(completeBookingByOperatorUseCase);
	}

	@Test
	void 일반_사용자가_부르면_403_FORBIDDEN이다() throws Exception {
		mockMvc.perform(withAccount(post(URL, UUID.randomUUID()), OPERATOR_UUID, AccountType.USER))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(completeBookingByOperatorUseCase);
	}

	@Test
	void 로그인하지_않으면_401이다() throws Exception {
		mockMvc.perform(post(URL, UUID.randomUUID()))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(completeBookingByOperatorUseCase);
	}

	@Test
	void 사찰_권한이_없으면_403_BOOKING_ACCESS_DENIED다() throws Exception {
		UUID bookingUuid = UUID.randomUUID();
		given(completeBookingByOperatorUseCase.completeBooking(bookingUuid, OPERATOR_UUID))
			.willThrow(new BusinessException(ErrorCode.BOOKING_ACCESS_DENIED));

		mockMvc.perform(withAccount(post(URL, bookingUuid), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("BOOKING_ACCESS_DENIED"));
	}

	@Test
	void 확정이_아니면_409_BOOKING_NOT_CONFIRMED다() throws Exception {
		UUID bookingUuid = UUID.randomUUID();
		given(completeBookingByOperatorUseCase.completeBooking(bookingUuid, OPERATOR_UUID))
			.willThrow(new BusinessException(ErrorCode.BOOKING_NOT_CONFIRMED));

		mockMvc.perform(withAccount(post(URL, bookingUuid), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_CONFIRMED"));
	}

	@Test
	void 회차가_끝나기_전이면_409_SCHEDULE_NOT_ENDED다() throws Exception {
		UUID bookingUuid = UUID.randomUUID();
		given(completeBookingByOperatorUseCase.completeBooking(bookingUuid, OPERATOR_UUID))
			.willThrow(new BusinessException(ErrorCode.SCHEDULE_NOT_ENDED));

		mockMvc.perform(withAccount(post(URL, bookingUuid), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("SCHEDULE_NOT_ENDED"));
	}

	@Test
	void 권한을_확인할_수_없으면_503이다() throws Exception {
		UUID bookingUuid = UUID.randomUUID();
		given(completeBookingByOperatorUseCase.completeBooking(bookingUuid, OPERATOR_UUID))
			.willThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		mockMvc.perform(withAccount(post(URL, bookingUuid), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.error.code").value("OPERATOR_PERMISSION_UNAVAILABLE"));
	}

	@Test
	void 운영자가_노쇼_처리하면_200이고_요청자가_처리자다() throws Exception {
		Booking booking = confirmedBooking();
		booking.markNoShow();
		given(markBookingNoShowByOperatorUseCase.markNoShow(booking.getUuid(), OPERATOR_UUID)).willReturn(booking);

		mockMvc.perform(withAccount(post(NO_SHOW_URL, booking.getUuid()), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.bookingUuid").value(booking.getUuid().toString()))
			.andExpect(jsonPath("$.data.bookingNumber").value("B20261101-0001"))
			.andExpect(jsonPath("$.data.status").value("NOSHOW"))
			.andExpect(jsonPath("$.error").doesNotExist());
	}

	@Test
	void 노쇼_예약_UUID_형식이_틀리면_400이고_유스케이스를_부르지_않는다() throws Exception {
		mockMvc.perform(withAccount(post(NO_SHOW_URL, "not-a-uuid"), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		verifyNoInteractions(markBookingNoShowByOperatorUseCase);
	}

	@Test
	void 일반_사용자가_노쇼_처리를_부르면_403_FORBIDDEN이다() throws Exception {
		mockMvc.perform(withAccount(post(NO_SHOW_URL, UUID.randomUUID()), OPERATOR_UUID, AccountType.USER))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(markBookingNoShowByOperatorUseCase);
	}

	@Test
	void 로그인하지_않고_노쇼_처리를_부르면_401이다() throws Exception {
		mockMvc.perform(post(NO_SHOW_URL, UUID.randomUUID()))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(markBookingNoShowByOperatorUseCase);
	}

	@Test
	void 노쇼_처리_오류는_오류_코드에_맞는_상태로_응답한다() throws Exception {
		assertNoShowError(ErrorCode.BOOKING_ACCESS_DENIED, 403);
		assertNoShowError(ErrorCode.BOOKING_NOT_FOUND, 404);
		assertNoShowError(ErrorCode.SCHEDULE_NOT_STARTED, 409);
		assertNoShowError(ErrorCode.BOOKING_NOT_CONFIRMED, 409);
		assertNoShowError(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE, 503);
	}

	private void assertNoShowError(ErrorCode errorCode, int httpStatus) throws Exception {
		UUID bookingUuid = UUID.randomUUID();
		given(markBookingNoShowByOperatorUseCase.markNoShow(bookingUuid, OPERATOR_UUID))
			.willThrow(new BusinessException(errorCode));

		mockMvc.perform(withAccount(post(NO_SHOW_URL, bookingUuid), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().is(httpStatus))
			.andExpect(jsonPath("$.error.code").value(errorCode.name()));
	}

	@Test
	void 운영자가_예약을_취소하면_200이고_요청자가_처리자이며_사유를_넘긴다() throws Exception {
		UUID bookingUuid = UUID.randomUUID();
		given(cancelBookingByOperatorUseCase.cancelBooking(bookingUuid, OPERATOR_UUID, "사찰 사정"))
			.willReturn(new BookingCancellation(bookingUuid, BookingStatus.CANCELED, 100, 80_000));

		mockMvc.perform(cancelAs(bookingUuid, AccountType.OPERATOR).content(CANCEL_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.bookingUuid").value(bookingUuid.toString()))
			.andExpect(jsonPath("$.data.status").value("CANCELED"))
			.andExpect(jsonPath("$.data.refundRate").value(100))
			.andExpect(jsonPath("$.data.refundAmount").value(80_000))
			.andExpect(jsonPath("$.error").doesNotExist());
	}

	@ParameterizedTest
	@EnumSource(value = AccountType.class, names = {"USER", "ADMIN"})
	void 운영자가_아니면_취소는_403_FORBIDDEN이다(AccountType accountType) throws Exception {
		mockMvc.perform(cancelAs(UUID.randomUUID(), accountType).content(CANCEL_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(cancelBookingByOperatorUseCase);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"cancelReason\": \"  \"}"})
	void 취소_사유가_없거나_공백이면_400_VALIDATION_FAILED이고_cancelReason_사유를_담는다(String body) throws Exception {
		mockMvc.perform(cancelAs(UUID.randomUUID(), AccountType.OPERATOR).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("cancelReason"))
			.andExpect(jsonPath("$.error.details[0].reason").value("취소 사유를 입력해주세요."));
		verifyNoInteractions(cancelBookingByOperatorUseCase);
	}

	@Test
	void 취소_사유가_255자를_넘으면_400_VALIDATION_FAILED다() throws Exception {
		String body = "{\"cancelReason\": \"" + "가".repeat(256) + "\"}";

		mockMvc.perform(cancelAs(UUID.randomUUID(), AccountType.OPERATOR).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("cancelReason"))
			.andExpect(jsonPath("$.error.details[0].reason").value("취소 사유는 255자 이하로 입력해주세요."));
		verifyNoInteractions(cancelBookingByOperatorUseCase);
	}

	@Test
	void 사찰_취소_권한이_없으면_403_BOOKING_ACCESS_DENIED다() throws Exception {
		givenCancelFails(ErrorCode.BOOKING_ACCESS_DENIED);

		mockMvc.perform(cancelAs(UUID.randomUUID(), AccountType.OPERATOR).content(CANCEL_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("BOOKING_ACCESS_DENIED"));
	}

	@Test
	void 없는_예약을_취소하면_404_BOOKING_NOT_FOUND다() throws Exception {
		givenCancelFails(ErrorCode.BOOKING_NOT_FOUND);

		mockMvc.perform(cancelAs(UUID.randomUUID(), AccountType.OPERATOR).content(CANCEL_BODY))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_FOUND"));
	}

	@Test
	void 취소할_수_없는_상태면_409_BOOKING_NOT_CANCELABLE이다() throws Exception {
		givenCancelFails(ErrorCode.BOOKING_NOT_CANCELABLE);

		mockMvc.perform(cancelAs(UUID.randomUUID(), AccountType.OPERATOR).content(CANCEL_BODY))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_CANCELABLE"));
	}

	@Test
	void 취소_권한을_확인할_수_없으면_503이다() throws Exception {
		givenCancelFails(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);

		mockMvc.perform(cancelAs(UUID.randomUUID(), AccountType.OPERATOR).content(CANCEL_BODY))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.error.code").value("OPERATOR_PERMISSION_UNAVAILABLE"));
	}

	private MockHttpServletRequestBuilder cancelAs(UUID bookingUuid, AccountType accountType) {
		return withAccount(post(CANCEL_URL, bookingUuid), OPERATOR_UUID, accountType)
			.contentType(MediaType.APPLICATION_JSON);
	}

	private void givenCancelFails(ErrorCode errorCode) {
		given(cancelBookingByOperatorUseCase.cancelBooking(any(), any(), any()))
			.willThrow(new BusinessException(errorCode));
	}

	private static Booking completedBooking() {
		Booking booking = confirmedBooking();
		booking.complete();
		return booking;
	}

	private static Booking confirmedBooking() {
		LocalDateTime placedAt = LocalDateTime.of(2026, 11, 1, 1, 0, 0);
		Booking booking = Booking.placeBuilder()
			.bookingNumber("B20261101-0001")
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("주말 템플스테이")
			.adultCount(1)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.idempotencyKey("key")
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[]")
			.placedAt(placedAt)
			.build();
		booking.confirm(UUID.randomUUID(), placedAt);
		return booking;
	}
}
