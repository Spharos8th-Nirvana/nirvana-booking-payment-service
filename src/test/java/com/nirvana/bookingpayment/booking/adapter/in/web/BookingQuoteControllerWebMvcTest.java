package com.nirvana.bookingpayment.booking.adapter.in.web;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.booking.application.port.in.BookingQuote;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingQuoteUseCase;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 예약 정보 확인 API의 요청 검증과 응답 모양을 확인한다. 인증 헤더 없이 호출한다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = BookingQuoteController.class,
	properties = InternalAuthTestHeaders.SECRET_PROPERTY)
class BookingQuoteControllerWebMvcTest {

	private static final String URL = "/api/v1/bookings/quote";
	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");
	private static final String RULES = "[{\"deadlineDaysBefore\":7,\"refundRate\":100}]";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private GetBookingQuoteUseCase getBookingQuoteUseCase;

	@Test
	void 회차와_인원을_주면_200이고_단가_최종_금액_취소_규정을_준다() throws Exception {
		given(getBookingQuoteUseCase.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 2, 1)).willReturn(quote());

		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("scheduleUuid", SCHEDULE_UUID.toString())
				.param("adultCount", "2")
				.param("youthCount", "1"))
			.andExpect(status().isOk())
			.andExpect(content().json("""
				{
				  "success": true,
				  "data": {
				    "scheduleUuid": "44444444-0000-0000-0000-000000000001",
				    "programUuid": "22222222-0000-0000-0000-000000000001",
				    "programTitle": "주말 템플스테이",
				    "templeName": "봉은사",
				    "startDate": "2027-02-01",
				    "adultCount": 2,
				    "youthCount": 1,
				    "adultPrice": 80000,
				    "youthPrice": 50000,
				    "totalPrice": 210000,
				    "remainingSeats": 7,
				    "refundRules": [{"deadlineDaysBefore": 7, "refundRate": 100}]
				  },
				  "error": null
				}
				"""));
	}

	@Test
	void 값이_틀리면_400이고_필드별_사유를_담는다() throws Exception {
		mockMvc.perform(get(URL)
				.param("scheduleUuid", SCHEDULE_UUID.toString())
				.param("adultCount", "-1")
				.param("youthCount", "0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[?(@.field == 'programUuid')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'adultCount')]").exists());
		verifyNoInteractions(getBookingQuoteUseCase);
	}

	@Test
	void 인원이_0명이면_400이다() throws Exception {
		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("scheduleUuid", SCHEDULE_UUID.toString())
				.param("adultCount", "0")
				.param("youthCount", "0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.details[?(@.field == 'headcountPositive')]").exists());
		verifyNoInteractions(getBookingQuoteUseCase);
	}

	@Test
	void 인원수가_100을_넘으면_400이고_필드별_사유를_담는다() throws Exception {
		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("scheduleUuid", SCHEDULE_UUID.toString())
				.param("adultCount", "101")
				.param("youthCount", "101"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[?(@.field == 'adultCount')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'youthCount')]").exists());
		verifyNoInteractions(getBookingQuoteUseCase);
	}

	@Test
	void 인원수가_100이면_통과한다() throws Exception {
		given(getBookingQuoteUseCase.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 100, 100)).willReturn(quote());

		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("scheduleUuid", SCHEDULE_UUID.toString())
				.param("adultCount", "100")
				.param("youthCount", "100"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true));
	}

	@Test
	void 판매_불가_회차면_409와_SCHEDULE_NOT_BOOKABLE이다() throws Exception {
		given(getBookingQuoteUseCase.getBookingQuote(PROGRAM_UUID, SCHEDULE_UUID, 1, 0))
			.willThrow(new BusinessException(ErrorCode.SCHEDULE_NOT_BOOKABLE));

		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("scheduleUuid", SCHEDULE_UUID.toString())
				.param("adultCount", "1")
				.param("youthCount", "0"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("SCHEDULE_NOT_BOOKABLE"));
	}

	private BookingQuote quote() {
		return new BookingQuote(SCHEDULE_UUID, PROGRAM_UUID, "주말 템플스테이", "봉은사", LocalDate.of(2027, 2, 1),
			2, 1, 80_000, 50_000, 210_000, 7, RULES);
	}
}
