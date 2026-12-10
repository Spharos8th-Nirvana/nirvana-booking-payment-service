package com.nirvana.bookingpayment.booking.adapter.out.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.internalauth.InternalAuthFilter;

// Member 권한 확인 요청 형식과, 거부·장애 응답을 어떻게 바꾸는지 본다. (MEM-INT-07)
class MemberOperatorPermissionAdapterTest {

	private static final String BASE_URL = "http://member.test";
	private static final String CHECK_URL = BASE_URL + "/internal/operator-authorizations/check";
	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID TEMPLE_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private final LoadBalancerClient loadBalancer = mock(LoadBalancerClient.class);
	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@Test
	void 인증_헤더_없이_권한_코드를_보내고_허용이면_true다() {
		server.expect(requestTo(CHECK_URL))
			.andExpect(method(HttpMethod.POST))
			.andExpect(headerDoesNotExist(InternalAuthFilter.INTERNAL_TOKEN))
			.andExpect(headerDoesNotExist(InternalAuthFilter.USER_ID))
			.andExpect(headerDoesNotExist(InternalAuthFilter.ACCOUNT_TYPE))
			.andExpect(content().json("""
				{"operatorUuid":"%s","templeUuid":"%s","action":"bookingAttendance"}
				""".formatted(OPERATOR_UUID, TEMPLE_UUID), JsonCompareMode.STRICT))
			.andRespond(withSuccess("""
				{"success":true,"data":{"allowed":true,"role":"STAFF","reason":null},"error":null}
				""", MediaType.APPLICATION_JSON));

		boolean allowed = adapter(BASE_URL).hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.BOOKING_ATTENDANCE);

		assertThat(allowed).isTrue();
		server.verify();
	}

	@Test
	void 다른_사찰이거나_권한이_꺼져_있으면_false다() {
		server.expect(requestTo(CHECK_URL))
			.andRespond(withSuccess("""
				{"success":true,"data":{"allowed":false,"role":null,"reason":"OTHER_TEMPLE"},"error":null}
				""", MediaType.APPLICATION_JSON));

		boolean allowed = adapter(BASE_URL).hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.BOOKING_ATTENDANCE);

		assertThat(allowed).isFalse();
	}

	@Test
	void Member가_오류를_주면_허용하지_않고_503_코드로_끝낸다() {
		server.expect(requestTo(CHECK_URL)).andRespond(withServerError());

		assertThatThrownBy(() -> adapter(BASE_URL).hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.BOOKING_ATTENDANCE))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
	}

	@Test
	void 응답에_결과가_없으면_허용하지_않고_503_코드로_끝낸다() {
		server.expect(requestTo(CHECK_URL))
			.andRespond(withSuccess("{\"success\":true,\"data\":null,\"error\":null}", MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> adapter(BASE_URL).hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.BOOKING_ATTENDANCE))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
	}

	@Test
	void 주소가_비어_있으면_Eureka의_member_service로_보낸다() {
		when(loadBalancer.choose("member-service")).thenReturn(
			new DefaultServiceInstance("member-1", "member-service", "member.eureka", 8082, false));
		server.expect(requestTo(URI.create("http://member.eureka:8082/internal/operator-authorizations/check")))
			.andRespond(withSuccess("""
				{"success":true,"data":{"allowed":true,"role":"OWNER","reason":null},"error":null}
				""", MediaType.APPLICATION_JSON));

		boolean allowed = adapter("").hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.BOOKING_ATTENDANCE);

		assertThat(allowed).isTrue();
	}

	@Test
	void Eureka에_Member가_없으면_503_코드로_끝낸다() {
		when(loadBalancer.choose("member-service")).thenReturn(null);

		assertThatThrownBy(() -> adapter("").hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.BOOKING_ATTENDANCE))
			.isInstanceOf(BusinessException.class)
			.extracting("errorCode").isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
	}

	private MemberOperatorPermissionAdapter adapter(String baseUrl) {
		return new MemberOperatorPermissionAdapter(builder, baseUrl, loadBalancer);
	}
}
