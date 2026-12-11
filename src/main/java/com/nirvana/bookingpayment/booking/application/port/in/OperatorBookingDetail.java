package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.PersonalInfoMasker;

// 운영자 예약 상세. 이름·연락처는 가리고, payment는 paymentRead 권한이 있을 때만 있다. (BK-22)
public record OperatorBookingDetail(
	UUID bookingUuid,
	String bookingNumber,
	String programTitle,
	LocalDate startDate,
	LocalDate endDate,
	int adultCount,
	int youthCount,
	int totalPrice,
	BookingStatus status,
	Contact contact,
	String requestNote,
	List<Participant> participants,
	List<BookingDetail.StatusHistory> statusHistories,
	BookingPaymentInfo payment
) {

	public static OperatorBookingDetail of(Booking booking, LocalDate startDate, LocalDate endDate,
		List<BookingParticipant> participants, List<BookingStatusHistory> histories, BookingPaymentInfo payment) {
		return new OperatorBookingDetail(booking.getUuid(), booking.getBookingNumber(), booking.getProgramTitle(),
			startDate, endDate, booking.getAdultCount(), booking.getYouthCount(), booking.getTotalPrice(),
			booking.getStatus(), Contact.from(booking), booking.getRequestNote(),
			participants.stream().map(Participant::from).toList(),
			histories.stream().map(BookingDetail.StatusHistory::from).toList(), payment);
	}

	// 가린 예약자 연락처. 전체 값은 연락처 보기 API로 준다.
	public record Contact(String name, String phone, String email) {

		static Contact from(Booking booking) {
			return new Contact(PersonalInfoMasker.maskName(booking.getContactName()),
				PersonalInfoMasker.maskPhone(booking.getContactPhone()),
				PersonalInfoMasker.maskEmail(booking.getContactEmail()));
		}
	}

	// 참가자는 이름(가림)·나이·구분·성별·대표 여부만 준다.
	public record Participant(boolean representative, String name, int age, ParticipantType type, Gender gender) {

		static Participant from(BookingParticipant participant) {
			return new Participant(participant.isRepresentative(), PersonalInfoMasker.maskName(participant.getName()),
				participant.getAge(), participant.getType(), participant.getGender());
		}
	}
}
