package com.nirvana.bookingpayment.booking.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.booking.application.port.in.ListScheduleAvailabilityUseCase;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;

// 요청 파라미터 검증과 응답 모양을 확인한다. 인증 헤더 없이 호출한다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = ScheduleAvailabilityController.class,
	properties = InternalAuthTestHeaders.SECRET_PROPERTY)
class ScheduleAvailabilityControllerWebMvcTest {

	private static final String URL = "/api/v1/bookings/availability";
	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000002");
	private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
	private static final LocalDate TO = LocalDate.of(2027, 1, 31);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ListScheduleAvailabilityUseCase listScheduleAvailabilityUseCase;

	@Test
	void 회차별_정원과_잔여_좌석을_공통_응답으로_준다() throws Exception {
		ScheduleInventory inventory = ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(PROGRAM_UUID)
			.templeUuid(UUID.randomUUID())
			.startDate(LocalDate.of(2027, 1, 5))
			.capacity(10)
			.reservedCount(9)
			.build();
		given(listScheduleAvailabilityUseCase.listScheduleAvailability(PROGRAM_UUID, FROM, TO))
			.willReturn(List.of(inventory));

		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("from", "2027-01-01")
				.param("to", "2027-01-31"))
			.andExpect(status().isOk())
			.andExpect(content().json("""
				{
				  "success": true,
				  "data": [
				    {
				      "scheduleUuid": "44444444-0000-0000-0000-000000000002",
				      "startDate": "2027-01-05",
				      "capacity": 10,
				      "remainingSeats": 1
				    }
				  ],
				  "error": null
				}
				""", JsonCompareMode.STRICT));
	}

	@Test
	void 시작일과_종료일이_같은_하루_조회도_된다() throws Exception {
		given(listScheduleAvailabilityUseCase.listScheduleAvailability(PROGRAM_UUID, FROM, FROM))
			.willReturn(List.of());

		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("from", "2027-01-01")
				.param("to", "2027-01-01"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").isEmpty());
	}

	@Test
	void 필수_파라미터가_없으면_400_VALIDATION_FAILED와_필드별_details를_준다() throws Exception {
		mockMvc.perform(get(URL))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(content().json("""
				{
				  "error": {
				    "details": [
				      { "field": "programUuid", "reason": "프로그램을 선택해주세요." },
				      { "field": "from", "reason": "조회 시작일을 입력해주세요." },
				      { "field": "to", "reason": "조회 종료일을 입력해주세요." }
				    ]
				  }
				}
				""", JsonCompareMode.LENIENT))
			.andExpect(jsonPath("$.error.details.length()").value(3));
		then(listScheduleAvailabilityUseCase).should(never()).listScheduleAvailability(any(), any(), any());
	}

	@Test
	void 종료일이_시작일보다_앞이면_400이다() throws Exception {
		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("from", "2027-01-31")
				.param("to", "2027-01-01"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details.length()").value(1))
			.andExpect(jsonPath("$.error.details[0].field").value("periodOrdered"))
			.andExpect(jsonPath("$.error.details[0].reason").value("조회 종료일은 시작일과 같거나 뒤여야 합니다."));
	}

	@Test
	void 조회_기간이_3개월을_넘으면_400이고_정확히_3개월은_된다() throws Exception {
		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("from", "2027-01-01")
				.param("to", "2027-04-02"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.details.length()").value(1))
			.andExpect(jsonPath("$.error.details[0].field").value("periodWithinLimit"))
			.andExpect(jsonPath("$.error.details[0].reason").value("조회 기간은 최대 3개월입니다."));

		mockMvc.perform(get(URL)
				.param("programUuid", PROGRAM_UUID.toString())
				.param("from", "2027-01-01")
				.param("to", "2027-04-01"))
			.andExpect(status().isOk());
	}

	@Test
	void 형식이_틀린_값은_400이고_필드별로_형식_오류를_준다() throws Exception {
		mockMvc.perform(get(URL)
				.param("programUuid", "not-a-uuid")
				.param("from", "2027-13-01")
				.param("to", "2027-01-31"))
			.andExpect(status().isBadRequest())
			.andExpect(content().json("""
				{
				  "error": {
				    "code": "VALIDATION_FAILED",
				    "details": [
				      { "field": "programUuid", "reason": "형식이 올바르지 않습니다." },
				      { "field": "from", "reason": "형식이 올바르지 않습니다." }
				    ]
				  }
				}
				""", JsonCompareMode.LENIENT))
			.andExpect(jsonPath("$.error.details.length()").value(2));
	}
}
