package com.nirvana.bookingpayment.booking.adapter.in.web;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.booking.application.port.in.ListCurrentBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;

// 사용자 약관 조회 응답 모양을 확인한다. DB 연결이 필요 없다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = BookingTermsController.class, properties = InternalAuthTestHeaders.SECRET_PROPERTY)
class BookingTermsControllerWebMvcTest {

	private static final String URL = "/api/v1/booking-terms";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ListCurrentBookingTermsUseCase listCurrentBookingTermsUseCase;

	@Test
	void 적용_중인_약관을_인증_헤더_없이_조회하고_버전은_보내지_않는다() throws Exception {
		UUID programUuid = UUID.randomUUID();
		BookingTerms terms = BookingTerms.builder()
			.uuid(UUID.randomUUID())
			.code(BookingTermsCode.PRIVACY_REQUIRED)
			.title("개인정보 수집·이용 동의 (필수)")
			.content("본문")
			.version("1.0")
			.required(true)
			.active(true)
			.effectiveAt(LocalDateTime.of(2026, 1, 1, 0, 0))
			.build();
		given(listCurrentBookingTermsUseCase.listCurrentBookingTerms(programUuid)).willReturn(List.of(terms));

		mockMvc.perform(get(URL).param("programUuid", programUuid.toString()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data[0].bookingTermsUuid").value(terms.getUuid().toString()))
			.andExpect(jsonPath("$.data[0].code").value("PRIVACY_REQUIRED"))
			.andExpect(jsonPath("$.data[0].required").value(true))
			.andExpect(jsonPath("$.data[0].version").doesNotExist())
			.andExpect(jsonPath("$.data[0].effectiveAt").doesNotExist());
	}

	@Test
	void programUuid_형식이_틀리면_400이다() throws Exception {
		mockMvc.perform(get(URL).param("programUuid", "not-a-uuid"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
	}
}
