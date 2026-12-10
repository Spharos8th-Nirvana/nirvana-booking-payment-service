package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.nirvana.bookingpayment.booking.application.port.in.BookingUsage;
import com.nirvana.bookingpayment.booking.application.port.in.CheckBookingUsageUseCase;
import com.nirvana.internalauth.InternalAuthConfiguration;
import com.nirvana.internalauth.InternalAuthFilter;

// 예약 사용 여부 확인 내부 API의 응답 형식, 요청 검증, 내부 토큰 처리를 확인한다. (BK-47, BK-51, PRG-X-010)
// 공통 인증 라이브러리 0.1.1은 /internal/** 에 헤더가 없으면 통과시키고, 토큰이 틀리면 401로 막는다.
@ImportAutoConfiguration(InternalAuthConfiguration.class)
@WebMvcTest(controllers = InternalBookingController.class, properties = SECRET_PROPERTY)
class InternalBookingControllerWebMvcTest {

	private static final String URL = "/internal/v1/bookings/usage-checks";
	private static final UUID TEMPLE_UUID = UUID.fromString("11111111-0000-0000-0000-000000000001");
	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");
	private static final String SCHEDULE_BODY = "{\"scheduleUuid\":\"" + SCHEDULE_UUID + "\"}";
	private static final String TEMPLE_BODY = "{\"templeUuid\":\"" + TEMPLE_UUID + "\"}";
	private static final String PROGRAM_BODY = "{\"programUuid\":\"" + PROGRAM_UUID + "\"}";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CheckBookingUsageUseCase checkBookingUsageUseCase;

	@Test
	void 헤더_없이_사찰로_물으면_사찰_기준_판정과_건수를_200으로_준다() throws Exception {
		given(checkBookingUsageUseCase.checkTempleUsage(TEMPLE_UUID)).willReturn(new BookingUsage(3L, true));

		mockMvc.perform(jsonPost(TEMPLE_BODY))
			.andExpect(status().isOk())
			.andExpect(content().json("""
				{
				  "success": true,
				  "data": { "hasOngoingBookings": true, "hasBookingHistory": true, "ongoingBookingCount": 3 },
				  "error": null
				}
				""", JsonCompareMode.STRICT));
	}

	@Test
	void 회차로_물으면_회차_기준_판정을_200으로_준다() throws Exception {
		given(checkBookingUsageUseCase.checkScheduleUsage(SCHEDULE_UUID)).willReturn(new BookingUsage(1L, true));

		mockMvc.perform(jsonPost(SCHEDULE_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.hasOngoingBookings").value(true))
			.andExpect(jsonPath("$.data.hasBookingHistory").value(true))
			.andExpect(jsonPath("$.data.ongoingBookingCount").value(1));
	}

	@Test
	void 프로그램으로_물으면_프로그램_기준_판정을_200으로_준다() throws Exception {
		given(checkBookingUsageUseCase.checkProgramUsage(PROGRAM_UUID)).willReturn(new BookingUsage(0L, true));

		mockMvc.perform(jsonPost(PROGRAM_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.hasOngoingBookings").value(false))
			.andExpect(jsonPath("$.data.hasBookingHistory").value(true))
			.andExpect(jsonPath("$.data.ongoingBookingCount").value(0));
	}

	@Test
	void 맞는_토큰만_보내도_200이다() throws Exception {
		given(checkBookingUsageUseCase.checkScheduleUsage(SCHEDULE_UUID)).willReturn(new BookingUsage(0L, false));

		mockMvc.perform(jsonPost(SCHEDULE_BODY).header(InternalAuthFilter.INTERNAL_TOKEN, SECRET))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.hasOngoingBookings").value(false))
			.andExpect(jsonPath("$.data.hasBookingHistory").value(false))
			.andExpect(jsonPath("$.data.ongoingBookingCount").value(0));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{}",
		"{\"templeUuid\":\"11111111-0000-0000-0000-000000000001\","
			+ "\"programUuid\":\"22222222-0000-0000-0000-000000000001\"}",
		"{\"programUuid\":\"22222222-0000-0000-0000-000000000001\","
			+ "\"scheduleUuid\":\"44444444-0000-0000-0000-000000000001\"}",
		"{\"templeUuid\":\"11111111-0000-0000-0000-000000000001\","
			+ "\"programUuid\":\"22222222-0000-0000-0000-000000000001\","
			+ "\"scheduleUuid\":\"44444444-0000-0000-0000-000000000001\"}"
	})
	void 없거나_2개_이상이면_400_VALIDATION_FAILED와_details를_준다(String body) throws Exception {
		mockMvc.perform(jsonPost(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details.length()").value(1))
			.andExpect(jsonPath("$.error.details[0].field").value("singleTarget"))
			.andExpect(jsonPath("$.error.details[0].reason")
				.value("templeUuid, programUuid, scheduleUuid 중 하나만 입력해주세요."));
		verifyNoInteractions(checkBookingUsageUseCase);
	}

	// JSON 본문의 형식 오류는 공통 처리대로 읽을 수 없는 본문(INVALID_REQUEST)이 된다.
	@Test
	void UUID_형식이_틀리면_400_INVALID_REQUEST다() throws Exception {
		mockMvc.perform(jsonPost("{\"scheduleUuid\":\"not-a-uuid\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		verifyNoInteractions(checkBookingUsageUseCase);
	}

	@Test
	void 토큰이_틀리면_401_INVALID_INTERNAL_TOKEN이다() throws Exception {
		mockMvc.perform(jsonPost(TEMPLE_BODY).header(InternalAuthFilter.INTERNAL_TOKEN, "wrong-token"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
		verifyNoInteractions(checkBookingUsageUseCase);
	}

	private MockHttpServletRequestBuilder jsonPost(String body) {
		return post(URL).contentType(MediaType.APPLICATION_JSON).content(body);
	}
}
