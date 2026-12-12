package com.nirvana.bookingpayment.payment.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Search;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthConfiguration;

@ImportAutoConfiguration(InternalAuthConfiguration.class)
@WebMvcTest(controllers = AdminPaymentController.class, properties = SECRET_PROPERTY)
class AdminPaymentControllerWebMvcTest {
	private static final String PATH = "/api/v1/admin/payments";
	private static final UUID ACCOUNT = UUID.randomUUID();

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private ListAdminPaymentsUseCase payments;

	@Test
	void validatesAccessAndPageSizeBeforeQuerying() throws Exception {
		mvc.perform(withAccount(get(PATH), ACCOUNT, AccountType.USER)).andExpect(status().isForbidden());
		mvc.perform(withAccount(get(PATH).param("size", "101"), ACCOUNT, AccountType.ADMIN))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(payments);
	}

	@Test
	void bindsFiltersAndDefaultPagination() throws Exception {
		var page = PageRequest.of(0, 20);
		given(payments.list(new Search("BK-1", TransactionType.REFUND, TransactionStatus.REQUESTED,
			PaymentMethod.CARD, true), page)).willReturn(Page.empty(page));

		mvc.perform(withAccount(get(PATH).param("number", " BK-1 ").param("type", "REFUND")
				.param("status", "REQUESTED").param("method", "CARD").param("needsReview", "true"), ACCOUNT,
				AccountType.ADMIN))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content").isEmpty())
			.andExpect(jsonPath("$.data.size").value(20));
	}
}
