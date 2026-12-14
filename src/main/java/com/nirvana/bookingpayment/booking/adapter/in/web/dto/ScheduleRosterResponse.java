package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.ScheduleRoster;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

import io.swagger.v3.oas.annotations.media.Schema;

// 운영자 회차 명단. 날짜는 한국 날짜이고 연락처는 마스킹하지 않는다. (BK-24)
public record ScheduleRosterResponse(
	Summary summary,
	List<Participant> participants
) {

	public static ScheduleRosterResponse from(ScheduleRoster roster) {
		ScheduleRoster.Headcount headcount = roster.headcount();
		Summary summary = new Summary(roster.scheduleUuid(), roster.startDate(), roster.endDate(),
			roster.programName(), roster.confirmedBookingCount(), headcount.total(), headcount.adult(),
			headcount.youth(), headcount.male(), headcount.female(), headcount.genderUnknown());
		return new ScheduleRosterResponse(summary, roster.participants().stream().map(Participant::from).toList());
	}

	@Schema(name = "ScheduleRosterSummary")
	public record Summary(UUID scheduleUuid, LocalDate startDate, LocalDate endDate, String programName,
		int confirmedBookingCount, int participantCount, int adultCount, int youthCount, int maleCount,
		int femaleCount, int genderUnknownCount) {
	}

	// 스웨거에서 예약 상세의 Participant와 합쳐지지 않게 이름을 따로 준다.
	@Schema(name = "ScheduleRosterParticipant")
	public record Participant(String bookingNumber, boolean representative, String name, int age,
		ParticipantType type, Gender gender, String phone, String countryCode) {

		static Participant from(ScheduleRoster.Participant participant) {
			return new Participant(participant.bookingNumber(), participant.representative(), participant.name(),
				participant.age(), participant.type(), participant.gender(), participant.phone(),
				participant.countryCode());
		}
	}
}
