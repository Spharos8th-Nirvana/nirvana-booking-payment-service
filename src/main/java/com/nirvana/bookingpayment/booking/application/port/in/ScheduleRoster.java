package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;

// 회차 확정 참가자 명단과 인원 요약. 현장 운영용이라 연락처를 가리지 않는다. (BK-24)
public record ScheduleRoster(
	UUID scheduleUuid,
	LocalDate startDate,
	LocalDate endDate,
	String programName,
	int confirmedBookingCount,
	Headcount headcount,
	List<Participant> participants
) {

	// bookings는 신청 순, participants는 대표 먼저·입력 순이어야 한다. 이 순서대로 명단을 만든다.
	public static ScheduleRoster of(ScheduleInventory schedule, String programName, List<Booking> bookings,
		List<BookingParticipant> participants) {
		Map<Long, List<BookingParticipant>> participantsByBooking = participants.stream()
			.collect(Collectors.groupingBy(BookingParticipant::getBookingId));
		List<Participant> roster = bookings.stream()
			.flatMap(booking -> participantsByBooking.getOrDefault(booking.getId(), List.of()).stream()
				.map(participant -> Participant.of(booking, participant)))
			.toList();
		return new ScheduleRoster(schedule.getScheduleUuid(), schedule.getStartDate(), schedule.getEndDate(),
			programName, bookings.size(), Headcount.count(roster), roster);
	}

	// 참가 인원 합과 구분·성별 인원. 성별을 입력하지 않은 참가자는 genderUnknown이다. (객실 배정용)
	public record Headcount(int total, int adult, int youth, int male, int female, int genderUnknown) {

		static Headcount count(List<Participant> roster) {
			return new Headcount(roster.size(), countType(roster, ParticipantType.ADULT),
				countType(roster, ParticipantType.YOUTH), countGender(roster, Gender.MALE),
				countGender(roster, Gender.FEMALE), countGender(roster, null));
		}

		private static int countType(List<Participant> roster, ParticipantType type) {
			return (int)roster.stream().filter(participant -> participant.type() == type).count();
		}

		private static int countGender(List<Participant> roster, Gender gender) {
			return (int)roster.stream().filter(participant -> participant.gender() == gender).count();
		}
	}

	// 명단 한 줄. phone은 참가자가 입력한 값이고 없으면 null이다.
	public record Participant(String bookingNumber, boolean representative, String name, int age,
		ParticipantType type, Gender gender, String phone, String countryCode) {

		static Participant of(Booking booking, BookingParticipant participant) {
			return new Participant(booking.getBookingNumber(), participant.isRepresentative(), participant.getName(),
				participant.getAge(), participant.getType(), participant.getGender(), participant.getPhone(),
				participant.getCountryCode());
		}
	}
}
