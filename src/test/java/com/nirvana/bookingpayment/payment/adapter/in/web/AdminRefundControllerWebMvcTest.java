package com.nirvana.bookingpayment.payment.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.RefundPage;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.Search;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundRecoveryUseCase;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthConfiguration;

@ImportAutoConfiguration(InternalAuthConfiguration.class)
@WebMvcTest(controllers = AdminRefundController.class, properties = SECRET_PROPERTY)
class AdminRefundControllerWebMvcTest {
	private static final String PATH = "/api/v1/admin/payment-refunds";
	private static final UUID ACCOUNT = UUID.randomUUID();

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private AdminRefundQueryUseCase queries;

	@MockitoBean
	private AdminRefundRecoveryUseCase recovery;

	@Test
	void allowsOnlyAdminsAndValidatesFiltersBeforeTheQuery() throws Exception {
		mvc.perform(withAccount(get(PATH), ACCOUNT, AccountType.USER)).andExpect(status().isForbidden());
		mvc.perform(withAccount(post(PATH + "/" + UUID.randomUUID() + "/retry"), ACCOUNT, AccountType.OPERATOR))
			.andExpect(status().isForbidden());
		mvc.perform(withAccount(get(PATH).param("size", "101"), ACCOUNT, AccountType.ADMIN))
			.andExpect(status().isBadRequest());
		mvc.perform(withAccount(get(PATH).param("from", "2026-12-10T00:00:00Z")
			.param("to", "2026-12-09T00:00:00Z"), ACCOUNT, AccountType.ADMIN)).andExpect(status().isBadRequest());
		verifyNoInteractions(queries, recovery);

		given(queries.list(new Search(TransactionStatus.FAILED, 0, 20, LocalDateTime.of(2026, 12, 9, 0, 0), null)))
			.willReturn(new RefundPage(List.of(), 0, 20, 0));
		mvc.perform(withAccount(get(PATH).param("status", "FAILED").param("from", "2026-12-09T09:00:00+09:00"),
			ACCOUNT, AccountType.ADMIN)).andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
	}
}
