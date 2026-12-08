package com.nirvana.bookingpayment.payment.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase.BookingPaymentStatus;
import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase.Status;

// 서비스 간 내부 조회는 인증 헤더 없이 통과하고, 판정 결과를 그대로 응답하는지 확인한다.
// 공통 인증 라이브러리 0.1.1부터 /internal/** 은 토큰을 요구하지 않는다(결정 34).
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = InternalPaymentController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class InternalPaymentControllerWebMvcTest {

	private static final UUID BOOKING_UUID = UUID.fromString("66666666-0000-0000-0000-000000000001");
	private static final UUID PAYMENT_UUID = UUID.fromString("77777777-0000-0000-0000-000000000001");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CheckBookingPaymentStatusUseCase checkBookingPaymentStatus;

	@Test
	void 인증_헤더_없이_결제_완료_상태와_승인_시각을_UTC로_응답한다() throws Exception {
		given(checkBookingPaymentStatus.check(BOOKING_UUID)).willReturn(
			new BookingPaymentStatus(Status.VALID_SUCCESS, PAYMENT_UUID, LocalDateTime.of(2026, 12, 8, 3, 0)));

		mockMvc.perform(get("/internal/payments").param("bookingUuid", BOOKING_UUID.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("VALID_SUCCESS"))
			.andExpect(jsonPath("$.data.paymentUuid").value(PAYMENT_UUID.toString()))
			.andExpect(jsonPath("$.data.approvedAt").value("2026-12-08T03:00:00Z"));
	}

	@Test
	void 결제가_없으면_NONE과_null_값을_응답한다() throws Exception {
		given(checkBookingPaymentStatus.check(BOOKING_UUID)).willReturn(BookingPaymentStatus.none());

		mockMvc.perform(get("/internal/payments").param("bookingUuid", BOOKING_UUID.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("NONE"))
			.andExpect(jsonPath("$.data.paymentUuid").doesNotExist())
			.andExpect(jsonPath("$.data.approvedAt").doesNotExist());
	}

	@Test
	void 결과가_정해지지_않았으면_IN_PROGRESS와_거래_UUID를_응답한다() throws Exception {
		given(checkBookingPaymentStatus.check(BOOKING_UUID)).willReturn(
			new BookingPaymentStatus(Status.IN_PROGRESS, PAYMENT_UUID, null));

		mockMvc.perform(get("/internal/payments").param("bookingUuid", BOOKING_UUID.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.data.paymentUuid").value(PAYMENT_UUID.toString()))
			.andExpect(jsonPath("$.data.approvedAt").doesNotExist());
	}

	@Test
	void bookingUuid가_없거나_UUID가_아니면_400() throws Exception {
		mockMvc.perform(get("/internal/payments")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/internal/payments").param("bookingUuid", "not-a-uuid"))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(checkBookingPaymentStatus);
	}
}
