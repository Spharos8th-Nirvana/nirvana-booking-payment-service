package com.nirvana.bookingpayment.booking.adapter.out.member;

import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.internalauth.InternalAuthFilter;

import lombok.extern.slf4j.Slf4j;

// Member POST /internal/operator-authorizations/check로 권한을 묻는다. 거부도 200(allowed=false)으로 온다. (MEM-INT-07)
// Member가 응답하지 않거나 응답이 틀리면 허용하지 않고 503으로 끝낸다.
@Slf4j
@Component
class MemberOperatorPermissionAdapter implements CheckOperatorPermissionPort {

	private static final String MEMBER_SERVICE_ID = "member-service";
	private static final String CHECK_PATH = "/internal/operator-authorizations/check";
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
	private static final Duration READ_TIMEOUT = Duration.ofSeconds(3);

	private final RestClient client;
	private final LoadBalancerClient loadBalancer;
	private final String baseUrl;

	@Autowired
	MemberOperatorPermissionAdapter(@Value("${booking.member.base-url:}") String baseUrl,
		@Value("${INTERNAL_TOKEN_SECRET}") String internalTokenSecret, LoadBalancerClient loadBalancer) {
		this(RestClient.builder().requestFactory(requestFactory()), baseUrl, internalTokenSecret, loadBalancer);
	}

	MemberOperatorPermissionAdapter(RestClient.Builder builder, String baseUrl, String internalTokenSecret,
		LoadBalancerClient loadBalancer) {
		this.client = builder.defaultHeader(InternalAuthFilter.INTERNAL_TOKEN, internalTokenSecret).build();
		this.baseUrl = baseUrl.strip().replaceFirst("/+$", "");
		this.loadBalancer = loadBalancer;
	}

	@Override
	public boolean hasPermission(UUID operatorUuid, UUID templeUuid, OperatorPermission permission) {
		CheckResponse response = requestCheck(new CheckRequest(operatorUuid, templeUuid, permission.getCode()));
		if (response == null || !response.success() || response.data() == null) {
			log.warn("Member 권한 확인 응답이 비어 있다. permission={}", permission.getCode());
			throw new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		}
		if (!response.data().allowed()) {
			log.info("운영자 권한 거부. operatorUuid={}, templeUuid={}, permission={}, reason={}", operatorUuid,
				templeUuid, permission.getCode(), response.data().reason());
		}
		return response.data().allowed();
	}

	private CheckResponse requestCheck(CheckRequest request) {
		try {
			return client.post()
				.uri(memberBaseUrl() + CHECK_PATH)
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(CheckResponse.class);
		} catch (RestClientException exception) {
			log.warn("Member 권한 확인 실패. permission={}", request.action(), exception);
			throw new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		}
	}

	// 주소를 비워 두면 Eureka에서 member-service를 찾는다.
	private String memberBaseUrl() {
		if (!baseUrl.isEmpty()) {
			return baseUrl;
		}
		ServiceInstance instance = loadBalancer.choose(MEMBER_SERVICE_ID);
		if (instance == null) {
			log.warn("Member 인스턴스를 찾지 못했다. serviceId={}", MEMBER_SERVICE_ID);
			throw new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);
		}
		return instance.getUri().toString();
	}

	private static SimpleClientHttpRequestFactory requestFactory() {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(CONNECT_TIMEOUT);
		factory.setReadTimeout(READ_TIMEOUT);
		return factory;
	}

	private record CheckRequest(UUID operatorUuid, UUID templeUuid, String action) {
	}

	private record CheckResponse(boolean success, CheckResult data) {
	}

	private record CheckResult(boolean allowed, String role, String reason) {
	}
}
