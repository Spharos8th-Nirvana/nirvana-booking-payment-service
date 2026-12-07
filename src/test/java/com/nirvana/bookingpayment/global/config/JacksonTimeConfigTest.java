package com.nirvana.bookingpayment.global.config;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.global.response.ApiResponse;

// 응답 JSON에서 LocalDateTime은 초 단위 + Z로, LocalDate·LocalTime은 오프셋 없이 나가는지 확인한다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = JacksonTimeConfigTest.TimeController.class,
	properties = InternalAuthTestHeaders.SECRET_PROPERTY)
@Import({JacksonTimeConfig.class, JacksonTimeConfigTest.TimeController.class})
class JacksonTimeConfigTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 시각은_초_단위에_Z를_붙여_내보내고_null은_null로_내보낸다() throws Exception {
		mockMvc.perform(get("/test/time"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.paidAt").value("2026-11-30T05:40:00Z"))
			.andExpect(jsonPath("$.data.createdAt").value("2026-11-30T05:40:01Z"))
			.andExpect(jsonPath("$.data.updatedAt").value("2026-11-30T05:40:02Z"))
			.andExpect(jsonPath("$.data.canceledAt").hasJsonPath())
			.andExpect(jsonPath("$.data.canceledAt").value(nullValue()));
	}

	@Test
	void 날짜와_시각은_오프셋_없이_그대로_내보낸다() throws Exception {
		mockMvc.perform(get("/test/time"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.checkInDate").value("2026-01-05"))
			.andExpect(jsonPath("$.data.startTime").value("14:00:00"));
	}

	record TimeResponse(
		LocalDateTime paidAt,
		LocalDateTime createdAt,
		LocalDateTime updatedAt,
		@Nullable LocalDateTime canceledAt,
		LocalDate checkInDate,
		LocalTime startTime
	) {
	}

	@RestController
	static class TimeController {

		@com.nirvana.internalauth.PublicAccess
		@GetMapping("/test/time")
		ApiResponse<TimeResponse> time() {
			return ApiResponse.success(new TimeResponse(
				LocalDateTime.of(2026, 11, 30, 5, 40, 0),
				LocalDateTime.of(2026, 11, 30, 5, 40, 1, 123_456_789),
				LocalDateTime.of(2026, 11, 30, 5, 40, 2, 500_000_000),
				null,
				LocalDate.of(2026, 1, 5),
				LocalTime.of(14, 0)));
		}
	}
}
