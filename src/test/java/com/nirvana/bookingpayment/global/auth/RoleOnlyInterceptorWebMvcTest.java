package com.nirvana.bookingpayment.global.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration;
import org.springframework.boot.micrometer.tracing.autoconfigure.MicrometerTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.brave.autoconfigure.BraveAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcObservationAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.global.response.ApiResponse;

// 실제 앱과 같은 MVC 설정(RequesterWebMvcConfig, GlobalExceptionHandler)으로 역할 제한을 확인한다. DB 연결이 필요 없다.
@WebMvcTest(controllers = {
	RoleOnlyInterceptorWebMvcTest.MethodRoleController.class,
	RoleOnlyInterceptorWebMvcTest.OperatorController.class
})
@Import({RoleOnlyInterceptorWebMvcTest.MethodRoleController.class, RoleOnlyInterceptorWebMvcTest.OperatorController.class})
@ImportAutoConfiguration({
	ObservationAutoConfiguration.class,
	MicrometerTracingAutoConfiguration.class,
	BraveAutoConfiguration.class,
	WebMvcObservationAutoConfiguration.class
})
class RoleOnlyInterceptorWebMvcTest {

	private static final String USER_ID_HEADER = "X-User-Id";
	private static final String ACCOUNT_TYPE_HEADER = "X-Account-Type";
	private static final String ACCOUNT_UUID = "3f2504e0-4f89-41d3-9a0c-0305e82c3301";
	private static final String USER_URL = "/test/role/user";
	private static final String OPERATOR_URL = "/test/role/operator";
	private static final String ADMIN_URL = "/test/role/admin";
	private static final String OPEN_URL = "/test/role/open";
	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
	private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

	@Autowired
	private MockMvc mockMvc;

	@ParameterizedTest
	@CsvSource({
		USER_URL + ", USER",
		OPERATOR_URL + ", OPERATOR",
		ADMIN_URL + ", ADMIN"
	})
	void 허용된_역할이면_통과한다(String url, String accountType) throws Exception {
		mockMvc.perform(get(url)
				.header(USER_ID_HEADER, ACCOUNT_UUID)
				.header(ACCOUNT_TYPE_HEADER, accountType))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").value(accountType));
	}

	@ParameterizedTest
	@CsvSource({
		USER_URL + ", OPERATOR",
		USER_URL + ", ADMIN",
		OPERATOR_URL + ", USER",
		OPERATOR_URL + ", ADMIN",
		ADMIN_URL + ", USER",
		ADMIN_URL + ", OPERATOR"
	})
	void 허용되지_않은_역할이면_403이다(String url, String accountType) throws Exception {
		mockMvc.perform(get(url)
				.header(USER_ID_HEADER, ACCOUNT_UUID)
				.header(ACCOUNT_TYPE_HEADER, accountType))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.error.message").value("접근 권한이 없습니다."));
	}

	@Test
	void 역할_제한_403은_공통_오류_형식이고_traceId를_담는다() throws Exception {
		mockMvc.perform(get(ADMIN_URL)
				.header("traceparent", TRACEPARENT)
				.header(USER_ID_HEADER, ACCOUNT_UUID)
				.header(ACCOUNT_TYPE_HEADER, "OPERATOR"))
			.andExpect(status().isForbidden())
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다.", "traceId": "%s" }
				}
				""".formatted(TRACE_ID), JsonCompareMode.STRICT));
	}

	@Test
	void 클래스에_붙인_역할_제한도_메서드마다_적용된다() throws Exception {
		mockMvc.perform(get(OPERATOR_URL + "/class")
				.header(USER_ID_HEADER, ACCOUNT_UUID)
				.header(ACCOUNT_TYPE_HEADER, "OPERATOR"))
			.andExpect(status().isOk());
		mockMvc.perform(get(OPERATOR_URL + "/class")
				.header(USER_ID_HEADER, ACCOUNT_UUID)
				.header(ACCOUNT_TYPE_HEADER, "USER"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
	}

	@Test
	void 역할_제한_API에_인증_헤더가_없으면_403이_아니라_401이다() throws Exception {
		expectUnauthorized(mockMvc.perform(get(USER_URL)));
		expectUnauthorized(mockMvc.perform(get(OPERATOR_URL + "/class")));
		expectUnauthorized(mockMvc.perform(get(ADMIN_URL)));
	}

	@Test
	void 역할_제한_API에_UUID나_역할_값이_틀리면_401이다() throws Exception {
		expectUnauthorized(mockMvc.perform(get(OPERATOR_URL)
			.header(USER_ID_HEADER, "not-a-uuid")
			.header(ACCOUNT_TYPE_HEADER, "OPERATOR")));
		expectUnauthorized(mockMvc.perform(get(OPERATOR_URL)
			.header(USER_ID_HEADER, ACCOUNT_UUID)
			.header(ACCOUNT_TYPE_HEADER, "OWNER")));
	}

	@Test
	void 역할_제한이_없는_API는_인증_헤더_없이도_통과한다() throws Exception {
		mockMvc.perform(get(OPEN_URL))
			.andExpect(status().isOk());
	}

	private void expectUnauthorized(ResultActions result) throws Exception {
		result
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.error.message").value("로그인이 필요합니다."));
	}

	@RestController
	static class MethodRoleController {

		@UserOnly
		@GetMapping(USER_URL)
		ApiResponse<String> user(@CurrentRequester Requester requester) {
			return ApiResponse.success(requester.accountType().name());
		}

		@OperatorOnly
		@GetMapping(OPERATOR_URL)
		ApiResponse<String> operator(@CurrentRequester Requester requester) {
			return ApiResponse.success(requester.accountType().name());
		}

		@AdminOnly
		@GetMapping(ADMIN_URL)
		ApiResponse<String> admin(@CurrentRequester Requester requester) {
			return ApiResponse.success(requester.accountType().name());
		}

		@GetMapping(OPEN_URL)
		ApiResponse<String> open() {
			return ApiResponse.success("ok");
		}
	}

	@OperatorOnly
	@RestController
	static class OperatorController {

		@GetMapping(OPERATOR_URL + "/class")
		ApiResponse<String> operatorByClass() {
			return ApiResponse.success("ok");
		}
	}
}
