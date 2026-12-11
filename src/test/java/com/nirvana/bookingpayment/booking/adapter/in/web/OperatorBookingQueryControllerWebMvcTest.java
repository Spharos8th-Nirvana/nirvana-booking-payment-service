package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.nirvana.bookingpayment.booking.application.port.in.BookingContact;
import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingContactUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetOperatorBookingDetailUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListOperatorBookingsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSummary;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthConfiguration;

// 운영자 예약 목록·상세·연락처 보기 API의 경로, 계정 유형 검사, 요청 검증, 오류 응답을 확인한다. DB 연결이 필요 없다. (BK-21, BK-22, BK-23)
@ImportAutoConfiguration(InternalAuthConfiguration.class)
@WebMvcTest(controllers = OperatorBookingQueryController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class OperatorBookingQueryControllerWebMvcTest {

	private static final String LIST_URL = "/api/v1/bookings";
	private static final String DETAIL_URL = "/api/v1/bookings/{bookingUuid}/operator-detail";
	private static final String CONTACT_URL = "/api/v1/bookings/{bookingUuid}/contact";
	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID TEMPLE_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID BOOKING_UUID = UUID.fromString("11111111-0000-0000-0000-000000000001");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ListOperatorBookingsUseCase listOperatorBookingsUseCase;
	@MockitoBean
	private GetOperatorBookingDetailUseCase getOperatorBookingDetailUseCase;
	@MockitoBean
	private GetBookingContactUseCase getBookingContactUseCase;

	@Test
	void 운영자가_목록을_조회하면_200이고_검색_조건과_취소_사유를_준다() throws Exception {
		given(listOperatorBookingsUseCase.listBookings(any(), any(), any())).willReturn(new PageImpl<>(List.of(
			new OperatorBookingSummary(BOOKING_UUID, "BK20270105ABCD2345", "봉은사", "홍*동", "템플스테이",
				LocalDate.of(2027, 2, 4), BookingStatus.CANCELED, UpdateByType.SYSTEM, "기한 만료")),
			PageRequest.of(1, 10), 11));

		mockMvc.perform(asOperator(get(LIST_URL))
				.param("templeUuid", TEMPLE_UUID.toString())
				.param("programTitle", " 템플 ")
				.param("bookingNumber", "")
				.param("contactName", "홍")
				.param("startDateFrom", "2027-02-01")
				.param("startDateTo", "2027-02-28")
				.param("status", "CANCELED")
				.param("page", "1")
				.param("size", "10"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.content[0].bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.content[0].contactName").value("홍*동"))
			.andExpect(jsonPath("$.data.content[0].templeName").value("봉은사"))
			.andExpect(jsonPath("$.data.content[0].startDate").value("2027-02-04"))
			.andExpect(jsonPath("$.data.content[0].status").value("CANCELED"))
			.andExpect(jsonPath("$.data.content[0].cancelByType").value("SYSTEM"))
			.andExpect(jsonPath("$.data.content[0].cancelReason").value("기한 만료"))
			.andExpect(jsonPath("$.data.totalElements").value(11));

		verify(listOperatorBookingsUseCase).listBookings(OPERATOR_UUID,
			new OperatorBookingSearchCondition(TEMPLE_UUID, "템플", null, "홍", LocalDate.of(2027, 2, 1),
				LocalDate.of(2027, 2, 28), BookingStatus.CANCELED),
			PageRequest.of(1, 10));
	}

	@Test
	void 사찰을_주지_않으면_400이고_templeUuid_필드를_알려_준다() throws Exception {
		mockMvc.perform(asOperator(get(LIST_URL)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("templeUuid"))
			.andExpect(jsonPath("$.error.details[0].reason").value("사찰을 선택해주세요."));
		verifyNoInteractions(listOperatorBookingsUseCase);
	}

	@Test
	void 날짜_형식이나_상태_값이_틀리면_400이다() throws Exception {
		mockMvc.perform(asOperator(get(LIST_URL))
				.param("templeUuid", TEMPLE_UUID.toString())
				.param("startDateFrom", "2027/02/01")
				.param("status", "APPROVED"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[?(@.field == 'startDateFrom')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'status')]").exists());
		verifyNoInteractions(listOperatorBookingsUseCase);
	}

	@Test
	void 날짜_범위가_거꾸로면_400이다() throws Exception {
		mockMvc.perform(asOperator(get(LIST_URL))
				.param("templeUuid", TEMPLE_UUID.toString())
				.param("startDateFrom", "2027-02-10")
				.param("startDateTo", "2027-02-01"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("startDateRangeOrdered"));
		verifyNoInteractions(listOperatorBookingsUseCase);
	}

	@Test
	void size가_100을_넘으면_400이다() throws Exception {
		mockMvc.perform(asOperator(get(LIST_URL))
				.param("templeUuid", TEMPLE_UUID.toString())
				.param("size", "101"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.details[0].field").value("size"));
		verifyNoInteractions(listOperatorBookingsUseCase);
	}

	@Test
	void 일반_회원이나_관리자는_403이고_인증_헤더가_없으면_401이다() throws Exception {
		for (AccountType type : List.of(AccountType.USER, AccountType.ADMIN)) {
			mockMvc.perform(withAccount(get(LIST_URL).param("templeUuid", TEMPLE_UUID.toString()), OPERATOR_UUID,
					type))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
			mockMvc.perform(withAccount(get(DETAIL_URL, BOOKING_UUID), OPERATOR_UUID, type))
				.andExpect(status().isForbidden());
			mockMvc.perform(withAccount(get(CONTACT_URL, BOOKING_UUID), OPERATOR_UUID, type))
				.andExpect(status().isForbidden());
		}
		mockMvc.perform(get(CONTACT_URL, BOOKING_UUID))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(listOperatorBookingsUseCase, getOperatorBookingDetailUseCase, getBookingContactUseCase);
	}

	@Test
	void 권한이_없으면_403_BOOKING_ACCESS_DENIED다() throws Exception {
		given(listOperatorBookingsUseCase.listBookings(any(), any(), any()))
			.willThrow(new BusinessException(ErrorCode.BOOKING_ACCESS_DENIED));

		mockMvc.perform(asOperator(get(LIST_URL)).param("templeUuid", TEMPLE_UUID.toString()))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("BOOKING_ACCESS_DENIED"));
	}

	@Test
	void 상세는_가린_연락처와_결제_정보를_준다() throws Exception {
		given(getOperatorBookingDetailUseCase.getBookingDetail(BOOKING_UUID, OPERATOR_UUID)).willReturn(
			new OperatorBookingDetail(BOOKING_UUID, "BK20270105ABCD2345", "템플스테이", LocalDate.of(2027, 2, 4),
				LocalDate.of(2027, 2, 5), 1, 0, 80_000, BookingStatus.CONFIRMED,
				new OperatorBookingDetail.Contact("홍*동", "010****5678", "ho**@example.com"), "채식",
				List.of(new OperatorBookingDetail.Participant(true, "홍*동", 30, ParticipantType.ADULT,
					Gender.MALE)),
				List.of(new BookingDetail.StatusHistory(BookingStatus.CONFIRMED, LocalDateTime.of(2027, 1, 5, 1, 30),
					UpdateByType.SYSTEM, "결제 승인")),
				new BookingPaymentInfo(UUID.randomUUID(), "CARD", 80_000, "SUCCEEDED", null)));

		mockMvc.perform(asOperator(get(DETAIL_URL, BOOKING_UUID)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.bookingNumber").value("BK20270105ABCD2345"))
			.andExpect(jsonPath("$.data.endDate").value("2027-02-05"))
			.andExpect(jsonPath("$.data.contact.name").value("홍*동"))
			.andExpect(jsonPath("$.data.contact.phone").value("010****5678"))
			.andExpect(jsonPath("$.data.contact.email").value("ho**@example.com"))
			.andExpect(jsonPath("$.data.requestNote").value("채식"))
			.andExpect(jsonPath("$.data.participants[0].name").value("홍*동"))
			.andExpect(jsonPath("$.data.participants[0].representative").value(true))
			.andExpect(jsonPath("$.data.statusHistories[0].updateByType").value("SYSTEM"))
			.andExpect(jsonPath("$.data.payment.method").value("CARD"))
			.andExpect(jsonPath("$.data.payment.amount").value(80_000));
	}

	@Test
	void 예약이_없으면_상세는_404다() throws Exception {
		given(getOperatorBookingDetailUseCase.getBookingDetail(BOOKING_UUID, OPERATOR_UUID))
			.willThrow(new BusinessException(ErrorCode.BOOKING_NOT_FOUND));

		mockMvc.perform(asOperator(get(DETAIL_URL, BOOKING_UUID)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_FOUND"));
	}

	@Test
	void 연락처_보기는_전체_연락처를_준다() throws Exception {
		given(getBookingContactUseCase.getBookingContact(BOOKING_UUID, OPERATOR_UUID))
			.willReturn(new BookingContact("홍길동", "01012345678", "hong@example.com"));

		mockMvc.perform(asOperator(get(CONTACT_URL, BOOKING_UUID)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.name").value("홍길동"))
			.andExpect(jsonPath("$.data.phone").value("01012345678"))
			.andExpect(jsonPath("$.data.email").value("hong@example.com"));
	}

	@Test
	void 예약_UUID_형식이_틀리면_400이고_Member_장애는_503이다() throws Exception {
		mockMvc.perform(asOperator(get(CONTACT_URL, "not-a-uuid")))
			.andExpect(status().isBadRequest());
		given(getBookingContactUseCase.getBookingContact(BOOKING_UUID, OPERATOR_UUID))
			.willThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		mockMvc.perform(asOperator(get(CONTACT_URL, BOOKING_UUID)))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.error.code").value("OPERATOR_PERMISSION_UNAVAILABLE"));
	}

	private MockHttpServletRequestBuilder asOperator(MockHttpServletRequestBuilder request) {
		return withAccount(request, OPERATOR_UUID, AccountType.OPERATOR);
	}
}
