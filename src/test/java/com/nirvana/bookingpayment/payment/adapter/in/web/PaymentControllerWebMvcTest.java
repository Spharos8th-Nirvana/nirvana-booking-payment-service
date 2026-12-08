package com.nirvana.bookingpayment.payment.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.internalauth.AccountType;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.payment.application.port.in.ApproveCardPaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.GetPaymentDetailUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListPaymentRefundsUseCase.DisplayStatus;
import com.nirvana.bookingpayment.payment.application.port.in.PreparePaymentUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.SubmitRefundAccountUseCase;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

// 결제 API의 계정 유형 제한과 요청자 전달만 확인한다. DB 연결이 필요 없다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = {PaymentController.class, RefundAccountController.class}, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class PaymentControllerWebMvcTest {

	private static final UUID ACCOUNT_ID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID BOOKING_UUID = UUID.fromString("66666666-0000-0000-0000-000000000001");
	private static final UUID PAYMENT_UUID = UUID.fromString("77777777-0000-0000-0000-000000000001");
	private static final String PREPARE_BODY = """
		{ "method": "CARD" }
		""";
	private static final String CONFIRM_BODY = """
		{ "paymentKey": "test-payment-key", "orderId": "77777777-0000-0000-0000-000000000001", "amount": 12500 }
		""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PreparePaymentUseCase preparePayment;

	@MockitoBean
	private GetPaymentDetailUseCase getPaymentDetail;

	@MockitoBean
	private ListBookingPaymentsUseCase listBookingPayments;

	@MockitoBean
	private ListPaymentRefundsUseCase listPaymentRefunds;

	@MockitoBean
	private ApproveCardPaymentUseCase approveCardPayment;

	@MockitoBean
	private IssueVirtualAccountUseCase issueVirtualAccount;

	@MockitoBean
	private SubmitRefundAccountUseCase submitRefundAccount;

	@Test
	void returnsOnlyRefundUuidAndStatusAfterAccountSubmission() throws Exception {
		var refundUuid = UUID.randomUUID();
		mockMvc.perform(withAccount(put("/api/v1/payments/{paymentUuid}/refunds/{refundUuid}/account",
			PAYMENT_UUID, refundUuid), ACCOUNT_ID, AccountType.USER)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"bankCode":"20","accountNumber":"001234","holderName":"테스트"}
				"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.refundUuid").value(refundUuid.toString()))
			.andExpect(jsonPath("$.data.status").value("REQUESTED"))
			.andExpect(jsonPath("$.data.accountNumber").doesNotExist());
		verify(submitRefundAccount).submit(PAYMENT_UUID, refundUuid, ACCOUNT_ID, "20", "001234", "테스트");
	}

	@Test
	void refundHistoryIsLimitedToUsersAndAdministrators() throws Exception {
		var path = "/api/v1/payments/{paymentUuid}/refunds";
		mockMvc.perform(get(path, PAYMENT_UUID)).andExpect(status().isUnauthorized());
		mockMvc.perform(withAccount(get(path, PAYMENT_UUID), ACCOUNT_ID, AccountType.OPERATOR))
			.andExpect(status().isForbidden());
		verifyNoInteractions(listPaymentRefunds);
	}

	@ParameterizedTest
	@CsvSource({"USER, false", "ADMIN, true"})
	void refundHistoryReturnsOnlyTheDisplayFields(AccountType accountType, boolean admin) throws Exception {
		var refundUuid = UUID.randomUUID();
		given(listPaymentRefunds.list(PAYMENT_UUID, ACCOUNT_ID, admin)).willReturn(new ListPaymentRefundsUseCase.Result(
			List.of(new ListPaymentRefundsUseCase.Item(refundUuid, 2500, RefundType.USER_CANCEL,
				DisplayStatus.NEEDS_ACCOUNT, LocalDateTime.of(2026, 12, 9, 3, 0)))));

		mockMvc.perform(withAccount(get("/api/v1/payments/{paymentUuid}/refunds", PAYMENT_UUID), ACCOUNT_ID, accountType))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.items[0].refundUuid").value(refundUuid.toString()))
			.andExpect(jsonPath("$.data.items[0].amount").value(2500))
			.andExpect(jsonPath("$.data.items[0].type").value("USER_CANCEL"))
			.andExpect(jsonPath("$.data.items[0].displayStatus").value("NEEDS_ACCOUNT"))
			.andExpect(jsonPath("$.data.items[0].updatedAt").value("2026-12-09T03:00:00Z"))
			.andExpect(jsonPath("$.data.items[0].status").doesNotExist())
			.andExpect(jsonPath("$.data.items[0].accountNumber").doesNotExist());
	}

	@Test
	void 결제_준비는_헤더가_없으면_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(post("/api/v1/bookings/{bookingUuid}/payments", BOOKING_UUID)
				.contentType(MediaType.APPLICATION_JSON)
				.header("Idempotency-Key", "key-1")
				.content(PREPARE_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(preparePayment);
	}

	@ParameterizedTest
	@ValueSource(strings = {"OPERATOR", "ADMIN"})
	void 결제_준비는_일반_회원이_아니면_403_FORBIDDEN이다(AccountType accountType) throws Exception {
		mockMvc.perform(withAccount(post("/api/v1/bookings/{bookingUuid}/payments", BOOKING_UUID), ACCOUNT_ID,
				accountType)
				.contentType(MediaType.APPLICATION_JSON)
				.header("Idempotency-Key", "key-1")
				.content(PREPARE_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(preparePayment);
	}

	@Test
	void 결제_상세는_헤더가_없으면_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(get("/api/v1/payments/{paymentUuid}", PAYMENT_UUID))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(getPaymentDetail);
	}

	@ParameterizedTest
	@CsvSource({"USER, false", "ADMIN, true"})
	void 결제_상세는_요청자_UUID와_관리자_조회_여부를_넘긴다(AccountType accountType, boolean admin) throws Exception {
		given(getPaymentDetail.getPayment(PAYMENT_UUID, ACCOUNT_ID, admin))
			.willThrow(new BusinessException(ErrorCode.PAYMENT_NOT_FOUND));

		mockMvc.perform(withAccount(get("/api/v1/payments/{paymentUuid}", PAYMENT_UUID), ACCOUNT_ID, accountType))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("PAYMENT_NOT_FOUND"));
		verify(getPaymentDetail).getPayment(PAYMENT_UUID, ACCOUNT_ID, admin);
	}

	@Test
	void 결제_준비_응답은_로컬_결제창_주소와_UTC_Z_만료_시각을_준다() throws Exception {
		var payment = new PaymentTransaction(PAYMENT_UUID, BOOKING_UUID, ACCOUNT_ID, "key-1",
			TransactionType.PAYMENT, PaymentMethod.CARD, 12500, TransactionStatus.READY, PAYMENT_UUID.toString(),
			LocalDateTime.of(2026, 11, 27, 5, 40, 0, 123_456_000), null, null);
		given(preparePayment.prepare(BOOKING_UUID, ACCOUNT_ID, PaymentMethod.CARD, "key-1"))
			.willReturn(new PreparePaymentUseCase.PreparedPayment(payment, "템플스테이"));

		mockMvc.perform(withAccount(post("/api/v1/bookings/{bookingUuid}/payments", BOOKING_UUID), ACCOUNT_ID,
				AccountType.USER)
				.contentType(MediaType.APPLICATION_JSON)
				.header("Idempotency-Key", "key-1")
				.content(PREPARE_BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.orderId").value(PAYMENT_UUID.toString()))
			.andExpect(jsonPath("$.data.paymentExpiresAt").value("2026-11-27T05:40:00Z"))
			.andExpect(jsonPath("$.data.successUrl").value("http://localhost:3000/payments/success"))
			.andExpect(jsonPath("$.data.failUrl").value("http://localhost:3000/payments/fail"));
	}

	@Test
	void 결제_상세의_승인_시각은_UTC_Z로_준다() throws Exception {
		var payment = new PaymentTransaction(PAYMENT_UUID, BOOKING_UUID, ACCOUNT_ID, "key-1",
			TransactionType.PAYMENT, PaymentMethod.CARD, 12500, TransactionStatus.SUCCEEDED, PAYMENT_UUID.toString(),
			null, LocalDateTime.of(2026, 11, 27, 5, 40), null);
		given(getPaymentDetail.getPayment(PAYMENT_UUID, ACCOUNT_ID, false)).willReturn(payment);

		mockMvc.perform(withAccount(get("/api/v1/payments/{paymentUuid}", PAYMENT_UUID), ACCOUNT_ID,
				AccountType.USER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.approvedAt").value("2026-11-27T05:40:00Z"));
	}

	@Test
	void 운영자는_결제_상세와_목록을_볼_수_없다() throws Exception {
		mockMvc.perform(withAccount(get("/api/v1/payments/{paymentUuid}", PAYMENT_UUID), ACCOUNT_ID,
				AccountType.OPERATOR))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		mockMvc.perform(withAccount(get("/api/v1/bookings/{bookingUuid}/payments", BOOKING_UUID), ACCOUNT_ID,
				AccountType.OPERATOR))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(getPaymentDetail, listBookingPayments);
	}

	@Test
	void 관리자는_예약의_결제_목록을_관리자로_조회한다() throws Exception {
		given(listBookingPayments.list(eq(BOOKING_UUID), eq(ACCOUNT_ID), eq(true), anyInt(), anyInt()))
			.willReturn(new ListBookingPaymentsUseCase.TransactionList(List.of(), 0, 20, 0));

		mockMvc.perform(withAccount(get("/api/v1/bookings/{bookingUuid}/payments", BOOKING_UUID), ACCOUNT_ID,
				AccountType.ADMIN))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 카드_승인은_요청자와_승인_값을_그대로_넘기고_결과_상태를_돌려준다() throws Exception {
		given(getPaymentDetail.getPayment(PAYMENT_UUID, ACCOUNT_ID, false)).willReturn(
			PaymentTransaction.prepare(BOOKING_UUID, ACCOUNT_ID, "key", PaymentMethod.CARD, 12500, null));
		var command = new ApproveCardPaymentUseCase.Command(PAYMENT_UUID, ACCOUNT_ID, "test-payment-key",
			PAYMENT_UUID.toString(), 12500);
		given(approveCardPayment.approve(command))
			.willReturn(new ApproveCardPaymentUseCase.Result(PAYMENT_UUID, TransactionStatus.SUCCEEDED));

		mockMvc.perform(withAccount(post("/api/v1/payments/{paymentUuid}/confirm", PAYMENT_UUID), ACCOUNT_ID,
				AccountType.USER)
				.contentType(MediaType.APPLICATION_JSON)
				.content(CONFIRM_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.paymentUuid").value(PAYMENT_UUID.toString()))
			.andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
			.andExpect(jsonPath("$.data.virtualAccount").doesNotExist());
		verify(approveCardPayment).approve(command);
	}

	@Test
	void confirmsVirtualAccountUsingTheExistingEndpoint() throws Exception {
		given(getPaymentDetail.getPayment(PAYMENT_UUID, ACCOUNT_ID, false)).willReturn(
			PaymentTransaction.prepare(BOOKING_UUID, ACCOUNT_ID, "key", PaymentMethod.VIRTUAL_ACCOUNT, 12500, null));
		var command = new IssueVirtualAccountUseCase.Command(PAYMENT_UUID, ACCOUNT_ID, "test-payment-key",
			PAYMENT_UUID.toString(), 12500);
		var details = new VirtualAccountDetails("20", "001234", "테스트", Instant.parse("2026-12-08T12:00:00Z"));
		given(issueVirtualAccount.issue(command)).willReturn(
			new IssueVirtualAccountUseCase.Result(PAYMENT_UUID, TransactionStatus.WAITING_DEPOSIT, details));

		mockMvc.perform(withAccount(post("/api/v1/payments/{paymentUuid}/confirm", PAYMENT_UUID), ACCOUNT_ID,
			AccountType.USER).contentType(MediaType.APPLICATION_JSON).content(CONFIRM_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.status").value("WAITING_DEPOSIT"))
			.andExpect(jsonPath("$.data.virtualAccount.accountNumber").value("001234"))
			.andExpect(jsonPath("$.data.virtualAccount.dueDate").value("2026-12-08T12:00:00Z"))
			.andExpect(jsonPath("$.data.virtualAccount.secret").doesNotExist());
		verifyNoInteractions(approveCardPayment);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{ \"orderId\": \"order\", \"amount\": 12500 }",
		"{ \"paymentKey\": \"key\", \"orderId\": \"order\", \"amount\": 0 }",
		"{ \"paymentKey\": \"key\", \"orderId\": \" \", \"amount\": 12500 }"
	})
	void 카드_승인은_값이_비거나_금액이_0_이하면_400이고_승인하지_않는다(String body) throws Exception {
		mockMvc.perform(withAccount(post("/api/v1/payments/{paymentUuid}/confirm", PAYMENT_UUID), ACCOUNT_ID,
				AccountType.USER)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(approveCardPayment);
	}

	@ParameterizedTest
	@ValueSource(strings = {"OPERATOR", "ADMIN"})
	void 카드_승인은_일반_회원이_아니면_403_FORBIDDEN이다(AccountType accountType) throws Exception {
		mockMvc.perform(withAccount(post("/api/v1/payments/{paymentUuid}/confirm", PAYMENT_UUID), ACCOUNT_ID,
				accountType)
				.contentType(MediaType.APPLICATION_JSON)
				.content(CONFIRM_BODY))
			.andExpect(status().isForbidden());
		verifyNoInteractions(approveCardPayment);
	}
}
