package com.nirvana.bookingpayment.global.auth;

import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.InternalAuthFilter;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.nirvana.bookingpayment.global.response.ApiResponse;

// 실제 앱과 같은 MVC 설정(InternalAuthConfiguration, GlobalExceptionHandler)으로 내부 인증 헤더 처리를 확인한다. (AUTH-36)
// 필터에서 막힌 응답의 traceId까지 보려고 Trace ID 전달에 필요한 자동 설정만 가져온다.
@WebMvcTest(controllers = {
	InternalAuthFilterWebMvcTest.SampleController.class,
	InternalAuthFilterWebMvcTest.OperatorController.class
}, properties = SECRET_PROPERTY)
@Import({InternalAuthFilterWebMvcTest.SampleController.class, InternalAuthFilterWebMvcTest.OperatorController.class})
@ImportAutoConfiguration({
	com.nirvana.internalauth.InternalAuthConfiguration.class,
	ObservationAutoConfiguration.class,
	MicrometerTracingAutoConfiguration.class,
	BraveAutoConfiguration.class,
	WebMvcObservationAutoConfiguration.class
})
class InternalAuthFilterWebMvcTest {

	private static final UUID ACCOUNT_ID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final String LOGIN_URL = "/test/auth/login";
	private static final String PUBLIC_URL = "/test/auth/public";
	private static final String USER_URL = "/test/auth/user";
	private static final String OPERATOR_URL = "/test/auth/operator";
	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
	private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

	@Autowired
	private MockMvc mockMvc;

	@ParameterizedTest
	@ValueSource(strings = {"USER", "OPERATOR", "ADMIN"})
	void 시크릿과_신원_헤더가_맞으면_요청자를_받는다(AccountType accountType) throws Exception {
		mockMvc.perform(withAccount(get(LOGIN_URL), ACCOUNT_ID, accountType))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").value(ACCOUNT_ID + " " + accountType));
	}

	@Test
	void 공개_조회는_헤더_없이_200이고_요청자는_null이다() throws Exception {
		mockMvc.perform(get(PUBLIC_URL))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").value("GUEST"));
	}

	@Test
	void 공개_조회도_로그인했으면_요청자를_받는다() throws Exception {
		mockMvc.perform(withAccount(get(PUBLIC_URL), ACCOUNT_ID, AccountType.USER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").value("USER"));
	}

	@Test
	void 로그인_필요_API에_헤더가_없으면_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(get(LOGIN_URL).header("traceparent", TRACEPARENT))
			.andExpect(status().isUnauthorized())
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "UNAUTHORIZED", "message": "로그인이 필요합니다.", "traceId": "%s" }
				}
				""".formatted(TRACE_ID), JsonCompareMode.STRICT));
	}

	@Test
	void 시크릿_없이_신원_헤더만_오면_401_INVALID_INTERNAL_TOKEN이고_traceId를_담는다() throws Exception {
		mockMvc.perform(get(PUBLIC_URL)
				.header("traceparent", TRACEPARENT)
				.header(InternalAuthFilter.USER_ID, ACCOUNT_ID.toString())
				.header(InternalAuthFilter.ACCOUNT_TYPE, "USER"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "INVALID_INTERNAL_TOKEN", "message": "게이트웨이를 거치지 않은 요청입니다.", "traceId": "%s" }
				}
				""".formatted(TRACE_ID), JsonCompareMode.STRICT));
	}

	@Test
	void 시크릿이_다르면_401_INVALID_INTERNAL_TOKEN이다() throws Exception {
		expectInvalidToken(mockMvc.perform(get(LOGIN_URL)
			.header(InternalAuthFilter.INTERNAL_TOKEN, SECRET + "x")
			.header(InternalAuthFilter.USER_ID, ACCOUNT_ID.toString())
			.header(InternalAuthFilter.ACCOUNT_TYPE, "USER")));
	}

	@Test
	void 신원_헤더가_하나만_있으면_401_INVALID_INTERNAL_TOKEN이다() throws Exception {
		expectInvalidToken(mockMvc.perform(get(LOGIN_URL)
			.header(InternalAuthFilter.INTERNAL_TOKEN, SECRET)
			.header(InternalAuthFilter.USER_ID, ACCOUNT_ID.toString())));
		expectInvalidToken(mockMvc.perform(get(LOGIN_URL)
			.header(InternalAuthFilter.INTERNAL_TOKEN, SECRET)
			.header(InternalAuthFilter.ACCOUNT_TYPE, "USER")));
		expectInvalidToken(mockMvc.perform(get(PUBLIC_URL)
			.header(InternalAuthFilter.USER_ID, ACCOUNT_ID.toString())));
	}

	@ParameterizedTest
	@CsvSource({
		"not-a-uuid, USER",
		"1-1-1-1-1, USER",
		"3f2504e0-4f89-41d3-9a0c-0305e82c3301, OWNER",
		"3f2504e0-4f89-41d3-9a0c-0305e82c3301, user"
	})
	void 신원_헤더_형식이_틀리면_401_INVALID_INTERNAL_TOKEN이다(String userId, String accountType) throws Exception {
		expectInvalidToken(mockMvc.perform(get(LOGIN_URL)
			.header(InternalAuthFilter.INTERNAL_TOKEN, SECRET)
			.header(InternalAuthFilter.USER_ID, userId)
			.header(InternalAuthFilter.ACCOUNT_TYPE, accountType)));
	}

	@ParameterizedTest
	@CsvSource({
		USER_URL + ", OPERATOR",
		USER_URL + ", ADMIN",
		OPERATOR_URL + ", USER",
		OPERATOR_URL + ", ADMIN"
	})
	void 계정_유형이_다르면_403_FORBIDDEN이다(String url, AccountType accountType) throws Exception {
		mockMvc.perform(withAccount(get(url), ACCOUNT_ID, accountType))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.error.message").value("접근 권한이 없습니다."));
	}

	@Test
	void 계정_유형이_맞으면_통과한다() throws Exception {
		mockMvc.perform(withAccount(get(USER_URL), ACCOUNT_ID, AccountType.USER))
			.andExpect(status().isOk());
		mockMvc.perform(withAccount(get(OPERATOR_URL), ACCOUNT_ID, AccountType.OPERATOR))
			.andExpect(status().isOk());
	}

	@Test
	void 계정_유형_제한_API에_헤더가_없으면_403이_아니라_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(get(USER_URL))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		mockMvc.perform(get(OPERATOR_URL))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"/actuator/test", "/v3/api-docs/test", "/swagger-ui/test"})
	void 헬스체크와_API_문서_경로는_검사하지_않는다(String url) throws Exception {
		mockMvc.perform(get(url).header(InternalAuthFilter.USER_ID, ACCOUNT_ID.toString()))
			.andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "too-short-secret"})
	void 시크릿이_없거나_32자보다_짧으면_값을_출력하지_않고_기동을_막는다(String secret) {
		assertThatThrownBy(() -> new InternalAuthFilter(secret, mock(HandlerExceptionResolver.class)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("INTERNAL_TOKEN_SECRET은 32자 이상이어야 합니다.");
	}

	private void expectInvalidToken(ResultActions result) throws Exception {
		result
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
	}

	@RestController
	static class SampleController {

		@com.nirvana.internalauth.RequireAccountType({com.nirvana.internalauth.AccountType.USER, com.nirvana.internalauth.AccountType.OPERATOR, com.nirvana.internalauth.AccountType.ADMIN})
		@GetMapping(LOGIN_URL)
		ApiResponse<String> login(@LoginAccount CurrentAccount account) {
			return ApiResponse.success(account.accountId() + " " + account.accountType());
		}

		@com.nirvana.internalauth.PublicAccess
		@GetMapping(PUBLIC_URL)
		ApiResponse<String> open(@LoginAccount(required = false) CurrentAccount account) {
			return ApiResponse.success(account == null ? "GUEST" : account.accountType().name());
		}

		@RequireAccountType(AccountType.USER)
		@GetMapping(USER_URL)
		ApiResponse<String> user() {
			return ApiResponse.success("ok");
		}

		@com.nirvana.internalauth.PublicAccess
		@GetMapping({"/actuator/test", "/v3/api-docs/test", "/swagger-ui/test"})
		ApiResponse<String> skipped() {
			return ApiResponse.success("ok");
		}
	}

	@RestController
	@RequireAccountType(AccountType.OPERATOR)
	static class OperatorController {

		@GetMapping(OPERATOR_URL)
		ApiResponse<String> operator() {
			return ApiResponse.success("ok");
		}
	}
}
