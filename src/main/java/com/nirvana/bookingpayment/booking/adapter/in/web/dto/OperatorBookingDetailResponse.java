package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingDetail;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

import io.swagger.v3.oas.annotations.media.Schema;

// 운영자 예약 상세. 이름·연락처는 가린 값이고, payment는 paymentRead 권한이 없으면 null이다. (BK-22)
public record OperatorBookingDetailResponse(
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
	List<BookingDetailResponse.StatusHistory> statusHistories,
	BookingPaymentInfo payment
) {

	public static OperatorBookingDetailResponse from(OperatorBookingDetail detail) {
		return new OperatorBookingDetailResponse(detail.bookingUuid(), detail.bookingNumber(), detail.programTitle(),
			detail.startDate(), detail.endDate(), detail.adultCount(), detail.youthCount(), detail.totalPrice(),
			detail.status(), Contact.from(detail.contact()), detail.requestNote(),
			detail.participants().stream().map(Participant::from).toList(),
			BookingDetailResponse.StatusHistory.fromAll(detail.statusHistories()), detail.payment());
	}

	// 스웨거에서 예약자 상세의 Contact와 합쳐지지 않게 이름을 따로 준다.
	@Schema(name = "OperatorBookingContact")
	public record Contact(String name, String phone, String email) {

		static Contact from(OperatorBookingDetail.Contact contact) {
			return new Contact(contact.name(), contact.phone(), contact.email());
		}
	}

	@Schema(name = "OperatorBookingParticipant")
	public record Participant(boolean representative, String name, int age, ParticipantType type, Gender gender) {

		static Participant from(OperatorBookingDetail.Participant participant) {
			return new Participant(participant.representative(), participant.name(), participant.age(),
				participant.type(), participant.gender());
		}
	}
}
