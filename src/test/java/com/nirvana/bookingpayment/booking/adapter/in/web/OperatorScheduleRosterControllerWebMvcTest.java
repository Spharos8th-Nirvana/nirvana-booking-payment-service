package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.nirvana.bookingpayment.booking.application.port.in.ListScheduleParticipantsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ScheduleRoster;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthConfiguration;

// 운영자 회차 명단 API의 경로, 계정 유형 검사, 오류 응답을 확인한다. DB 연결이 필요 없다. (BK-24)
@ImportAutoConfiguration(InternalAuthConfiguration.class)
@WebMvcTest(controllers = OperatorScheduleRosterController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class OperatorScheduleRosterControllerWebMvcTest {

	private static final String URL = "/api/v1/bookings/schedules/{scheduleUuid}/participants";
	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID SCHEDULE_UUID = UUID.fromString("5a1b0000-0000-4000-8000-000000000001");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ListScheduleParticipantsUseCase listScheduleParticipantsUseCase;

	@Test
	void 운영자가_부르면_200이고_요약과_명단을_준다() throws Exception {
		given(listScheduleParticipantsUseCase.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID))
			.willReturn(roster());

		mockMvc.perform(withAccount(get(URL, SCHEDULE_UUID), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.summary.scheduleUuid").value(SCHEDULE_UUID.toString()))
			.andExpect(jsonPath("$.data.summary.startDate").value("2026-12-20"))
			.andExpect(jsonPath("$.data.summary.programName").value("주말 템플스테이"))
			.andExpect(jsonPath("$.data.summary.confirmedBookingCount").value(1))
			.andExpect(jsonPath("$.data.summary.participantCount").value(2))
			.andExpect(jsonPath("$.data.summary.adultCount").value(1))
			.andExpect(jsonPath("$.data.summary.youthCount").value(1))
			.andExpect(jsonPath("$.data.summary.maleCount").value(1))
			.andExpect(jsonPath("$.data.summary.femaleCount").value(1))
			.andExpect(jsonPath("$.data.summary.genderUnknownCount").value(0))
			.andExpect(jsonPath("$.data.participants[0].bookingNumber").value("B20261201-0001"))
			.andExpect(jsonPath("$.data.participants[0].representative").value(true))
			.andExpect(jsonPath("$.data.participants[0].phone").value("01011112222"))
			.andExpect(jsonPath("$.data.participants[1].type").value("YOUTH"))
			.andExpect(jsonPath("$.data.participants[1].phone").doesNotExist())
			.andExpect(jsonPath("$.error").doesNotExist());
	}

	@Test
	void 회차_UUID_형식이_틀리면_400이고_유스케이스를_부르지_않는다() throws Exception {
		mockMvc.perform(withAccount(get(URL, "not-a-uuid"), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		verifyNoInteractions(listScheduleParticipantsUseCase);
	}

	@Test
	void 로그인하지_않으면_401이다() throws Exception {
		mockMvc.perform(get(URL, SCHEDULE_UUID))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(listScheduleParticipantsUseCase);
	}

	@ParameterizedTest
	@EnumSource(value = AccountType.class, names = {"USER", "ADMIN"})
	void 운영자가_아니면_403_FORBIDDEN이다(AccountType accountType) throws Exception {
		mockMvc.perform(withAccount(get(URL, SCHEDULE_UUID), OPERATOR_UUID, accountType))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(listScheduleParticipantsUseCase);
	}

	@Test
	void 사찰_권한이_없으면_403_BOOKING_ACCESS_DENIED다() throws Exception {
		givenFailure(ErrorCode.BOOKING_ACCESS_DENIED);

		mockMvc.perform(withAccount(get(URL, SCHEDULE_UUID), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("BOOKING_ACCESS_DENIED"));
	}

	@Test
	void 회차가_없으면_404_SCHEDULE_NOT_FOUND다() throws Exception {
		givenFailure(ErrorCode.SCHEDULE_NOT_FOUND);

		mockMvc.perform(withAccount(get(URL, SCHEDULE_UUID), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("SCHEDULE_NOT_FOUND"));
	}

	@Test
	void 권한을_확인할_수_없으면_503이다() throws Exception {
		givenFailure(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE);

		mockMvc.perform(withAccount(get(URL, SCHEDULE_UUID), OPERATOR_UUID, AccountType.OPERATOR))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.error.code").value("OPERATOR_PERMISSION_UNAVAILABLE"));
	}

	private void givenFailure(ErrorCode errorCode) {
		given(listScheduleParticipantsUseCase.listScheduleParticipants(SCHEDULE_UUID, OPERATOR_UUID))
			.willThrow(new BusinessException(errorCode));
	}

	private static ScheduleRoster roster() {
		List<ScheduleRoster.Participant> participants = List.of(
			new ScheduleRoster.Participant("B20261201-0001", true, "김대표", 40, ParticipantType.ADULT, Gender.MALE,
				"01011112222", "KR"),
			new ScheduleRoster.Participant("B20261201-0001", false, "김동반", 15, ParticipantType.YOUTH,
				Gender.FEMALE, null, "KR"));
		return new ScheduleRoster(SCHEDULE_UUID, LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 21),
			"주말 템플스테이", 1, new ScheduleRoster.Headcount(2, 1, 1, 1, 1, 0), participants);
	}
}
