package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSummary;
import com.nirvana.bookingpayment.booking.application.port.in.ListAdminBookingsUseCase;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.internalauth.AccountType;

// 관리자 전체 예약 조회의 권한, 검색 조건 전달, 요청 검증을 확인한다. DB 연결이 필요 없다. (BK-31)
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = AdminBookingController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class AdminBookingControllerWebMvcTest {

	private static final String URL = "/api/v1/admin/bookings";
	private static final UUID ACCOUNT_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID BOOKING_UUID = UUID.fromString("11111111-0000-0000-0000-000000000001");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ListAdminBookingsUseCase listAdminBookingsUseCase;

	@Test
	void 관리자가_조회하면_200이고_검색_조건과_페이지를_넘긴다() throws Exception {
		Pageable pageable = PageRequest.of(1, 10);
		given(listAdminBookingsUseCase.listBookings(any(), any())).willReturn(new PageImpl<>(List.of(
			new AdminBookingSummary(BOOKING_UUID, "BK20270105ABCD2345", "봉은사", "홍길동", "템플스테이",
				LocalDate.of(2027, 2, 4), BookingStatus.CONFIRMED)), pageable, 11));

		mockMvc.perform(asAdmin(get(URL))
				.param("bookingNumber", " BK2027 ")
				.param("templeName", "봉은")
				.param("contactName", "")
				.param("status", "CONFIRMED")
				.param("page", "1")
				.param("size", "10"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.content[0].bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.content[0].bookingNumber").value("BK20270105ABCD2345"))
			.andExpect(jsonPath("$.data.content[0].templeName").value("봉은사"))
			.andExpect(jsonPath("$.data.content[0].contactName").value("홍길동"))
			.andExpect(jsonPath("$.data.content[0].programTitle").value("템플스테이"))
			.andExpect(jsonPath("$.data.content[0].startDate").value("2027-02-04"))
			.andExpect(jsonPath("$.data.content[0].status").value("CONFIRMED"))
			.andExpect(jsonPath("$.data.page").value(1))
			.andExpect(jsonPath("$.data.size").value(10))
			.andExpect(jsonPath("$.data.totalElements").value(11))
			.andExpect(jsonPath("$.data.totalPages").value(2));

		ArgumentCaptor<AdminBookingSearchCondition> condition = ArgumentCaptor.forClass(
			AdminBookingSearchCondition.class);
		verify(listAdminBookingsUseCase).listBookings(condition.capture(), any());
		assertThat(condition.getValue())
			.isEqualTo(new AdminBookingSearchCondition("BK2027", "봉은", null, BookingStatus.CONFIRMED));
	}

	@Test
	void 조건_없이_조회하면_page_0_size_20이다() throws Exception {
		given(listAdminBookingsUseCase.listBookings(any(), any())).willReturn(new PageImpl<>(List.of()));

		mockMvc.perform(asAdmin(get(URL))).andExpect(status().isOk());

		verify(listAdminBookingsUseCase).listBookings(new AdminBookingSearchCondition(null, null, null, null),
			PageRequest.of(0, 20));
	}

	@Test
	void 사용자나_운영자는_403이다() throws Exception {
		mockMvc.perform(withAccount(get(URL), ACCOUNT_UUID, AccountType.USER))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		mockMvc.perform(withAccount(get(URL), ACCOUNT_UUID, AccountType.OPERATOR))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(listAdminBookingsUseCase);
	}

	@Test
	void 인증_헤더가_없으면_401이다() throws Exception {
		mockMvc.perform(get(URL))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(listAdminBookingsUseCase);
	}

	@Test
	void 없는_상태_값이면_400이고_status_필드를_알려_준다() throws Exception {
		mockMvc.perform(asAdmin(get(URL)).param("status", "APPROVED"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("status"))
			.andExpect(jsonPath("$.error.details[0].reason").value("형식이 올바르지 않습니다."));
		verifyNoInteractions(listAdminBookingsUseCase);
	}

	@Test
	void size가_100을_넘거나_page가_음수면_400이다() throws Exception {
		mockMvc.perform(asAdmin(get(URL)).param("size", "101").param("page", "-1"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details.length()").value(2))
			.andExpect(jsonPath("$.error.details[?(@.field == 'size')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'page')]").exists());
		verifyNoInteractions(listAdminBookingsUseCase);
	}

	@Test
	void 검색어가_칸_길이를_넘으면_400이다() throws Exception {
		mockMvc.perform(asAdmin(get(URL)).param("contactName", "가".repeat(51)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("contactName"));
		verifyNoInteractions(listAdminBookingsUseCase);
	}

	private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
		return withAccount(request, ACCOUNT_UUID, AccountType.ADMIN);
	}
}
