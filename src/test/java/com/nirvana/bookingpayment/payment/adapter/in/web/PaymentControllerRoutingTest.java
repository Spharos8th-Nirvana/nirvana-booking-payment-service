package com.nirvana.bookingpayment.payment.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.handler;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PaymentControllerRoutingTest {

	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
		new PaymentController(null, null, null, null)).build();

	@ParameterizedTest
	@CsvSource({
		"POST, /api/v1/bookings/invalid-uuid/payments, prepare",
		"GET, /api/v1/bookings/invalid-uuid/payments, list",
		"GET, /api/v1/payments/invalid-uuid, detail"
	})
	void 게이트웨이_경로가_결제_컨트롤러에_매핑된다(String method, String path, String handlerMethod) throws Exception {
		// UUID 검증에서 멈추므로 핸들러 선택만 확인한다.
		mvc.perform(request(HttpMethod.valueOf(method), path))
			.andExpect(handler().handlerType(PaymentController.class))
			.andExpect(handler().methodName(handlerMethod))
			.andExpect(status().isBadRequest());
	}
}
