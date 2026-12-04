package com.nirvana.bookingpayment.global.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.micrometer.tracing.Tracer;

class GlobalExceptionHandlerTest {

	private static final String INTERNAL_DETAIL = "SELECT password FROM members WHERE id = 1";

	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new TestController())
		.setControllerAdvice(new GlobalExceptionHandler(noTracer()))
		.build();

	@Test
	void 성공_응답은_success_true_data_error_null이다() throws Exception {
		mockMvc.perform(get("/test/success"))
			.andExpect(status().isOk())
			.andExpect(content().json("""
				{ "success": true, "data": "ok", "error": null }
				""", JsonCompareMode.STRICT));
	}

	@Test
	void BusinessException은_ErrorCode의_상태코드와_실패_응답을_준다() throws Exception {
		ErrorCode errorCode = ErrorCode.INTERNAL_SERVER_ERROR;

		mockMvc.perform(get("/test/business"))
			.andExpect(status().is(errorCode.getStatus().value()))
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "%s", "message": "%s", "traceId": null }
				}
				""".formatted(errorCode.getCode(), errorCode.getMessage()), JsonCompareMode.STRICT));
	}

	// 예약 코드마다 정한 상태코드를 여기에 고정해, 상태코드가 바뀌면 테스트가 깨지게 한다.
	@ParameterizedTest(name = "{0} -> {1}")
	@CsvSource({
		"BOOKING_NOT_FOUND, 404",
		"BOOKING_ACCESS_DENIED, 403",
		"SCHEDULE_NOT_FOUND, 404",
		"SCHEDULE_NOT_BOOKABLE, 409",
		"SCHEDULE_SEATS_INSUFFICIENT, 409",
		"SCHEDULE_LOCK_FAILED, 409",
		"DUPLICATE_PENDING_BOOKING, 409",
		"BOOKING_POLICY_UNAVAILABLE, 409",
		"PARTICIPANT_GENDER_REQUIRED, 400",
		"PARTICIPANT_TYPE_NOT_CHANGEABLE, 400",
		"TERMS_NOT_FOUND, 404",
		"REQUIRED_TERMS_NOT_AGREED, 400",
		"TERMS_NOT_MODIFIABLE, 409",
		"BOOKING_NOT_PENDING_PAYMENT, 409",
		"BOOKING_PAYMENT_EXPIRED, 409",
		"BOOKING_NOT_CANCELABLE, 409",
		"BOOKING_NOT_MODIFIABLE, 409",
		"BOOKING_MODIFY_DEADLINE_PASSED, 409",
		"BOOKING_NOT_CONFIRMED, 409",
		"SCHEDULE_NOT_ENDED, 409",
		"SCHEDULE_NOT_STARTED, 409",
		"BOOKING_NOT_CORRECTABLE, 409",
		"BOOKING_IDEMPOTENCY_KEY_REUSED, 409"
	})
	void 예약_에러코드는_정한_상태코드와_공통_실패_응답을_준다(ErrorCode errorCode, int expectedStatus) throws Exception {
		mockMvc.perform(get("/test/business/{code}", errorCode.name()))
			.andExpect(status().is(expectedStatus))
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "%s", "message": "%s", "traceId": null }
				}
				""".formatted(errorCode.getCode(), errorCode.getMessage()), JsonCompareMode.STRICT));
	}

	@Test
	void 예상하지_못한_예외는_500과_일반화된_메시지를_주고_내부_정보를_노출하지_않는다() throws Exception {
		String body = mockMvc.perform(get("/test/unexpected"))
			.andExpect(status().isInternalServerError())
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "INTERNAL_SERVER_ERROR", "message": "서버 내부 오류가 발생했습니다.", "traceId": null }
				}
				""", JsonCompareMode.STRICT))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(body).doesNotContain(INTERNAL_DETAIL, "IllegalStateException", "at com.nirvana");
	}

	// Tracer 빈이 없는 환경: Trace ID를 구할 수 없을 때도 오류 응답이 나가는지 본다.
	private static ObjectProvider<Tracer> noTracer() {
		return new DefaultListableBeanFactory().getBeanProvider(Tracer.class);
	}

	@RestController
	static class TestController {

		@GetMapping("/test/success")
		ApiResponse<String> success() {
			return ApiResponse.success("ok");
		}

		@GetMapping("/test/business")
		ApiResponse<Void> business() {
			throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
		}

		@GetMapping("/test/business/{code}")
		ApiResponse<Void> businessByCode(@PathVariable String code) {
			throw new BusinessException(ErrorCode.valueOf(code));
		}

		@GetMapping("/test/unexpected")
		ApiResponse<Void> unexpected() {
			throw new IllegalStateException(INTERNAL_DETAIL);
		}
	}
}
