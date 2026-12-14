package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

import io.swagger.v3.oas.annotations.media.Schema;

// 예약 상세. refundGuide는 취소할 수 있는 예약에만 있다. (BK-11)
public record BookingDetailResponse(
	UUID bookingUuid,
	String bookingNumber,
	String templeName,
	String programTitle,
	LocalDate startDate,
	int adultCount,
	int youthCount,
	int totalPrice,
	BookingStatus status,
	LocalDateTime paymentExpiresAt,
	Contact contact,
	List<Participant> participants,
	List<StatusHistory> statusHistories,
	RefundGuide refundGuide
) {

	public static BookingDetailResponse from(BookingDetail detail) {
		return new BookingDetailResponse(detail.bookingUuid(), detail.bookingNumber(), detail.templeName(),
			detail.programTitle(), detail.startDate(), detail.adultCount(), detail.youthCount(), detail.totalPrice(),
			detail.status(), detail.paymentExpiresAt(), Contact.from(detail.contact()),
			detail.participants().stream().map(Participant::from).toList(),
			StatusHistory.fromAll(detail.statusHistories()), RefundGuide.from(detail.refundGuide()));
	}

	// 스웨거에서 운영자 상세의 Contact와 합쳐지지 않게 이름을 따로 준다.
	@Schema(name = "BookingDetailContact")
	public record Contact(String name, String phone, Integer age, Gender gender, ParticipantType type,
		String countryCode, String region, String email, String requestNote) {

		static Contact from(BookingDetail.Contact contact) {
			return new Contact(contact.name(), contact.phone(), contact.age(), contact.gender(), contact.type(),
				contact.countryCode(), contact.region(), contact.email(), contact.requestNote());
		}
	}

	@Schema(name = "BookingDetailParticipant")
	public record Participant(boolean representative, String name, int age, Gender gender, String countryCode,
		String phone, String email, ParticipantType type, int price) {

		static Participant from(BookingDetail.Participant participant) {
			return new Participant(participant.representative(), participant.name(), participant.age(),
				participant.gender(), participant.countryCode(), participant.phone(), participant.email(),
				participant.type(), participant.price());
		}
	}

	// 운영자 예약 상세도 같은 모양으로 쓴다.
	@Schema(name = "BookingStatusHistory")
	public record StatusHistory(BookingStatus status, LocalDateTime createdAt, UpdateByType updateByType,
		String changeReason) {

		static List<StatusHistory> fromAll(List<BookingDetail.StatusHistory> histories) {
			return histories.stream()
				.map(history -> new StatusHistory(history.status(), history.createdAt(), history.updateByType(),
					history.changeReason()))
				.toList();
		}
	}

	// refundable이 false면 환불 불가 기간이다.
	@Schema(name = "BookingRefundGuide")
	public record RefundGuide(List<RefundRule> rules, long daysBeforeStart, RefundRule todayRule, boolean refundable) {

		static RefundGuide from(BookingDetail.RefundGuide guide) {
			if (guide == null) {
				return null;
			}
			return new RefundGuide(guide.rules(), guide.daysBeforeStart(), guide.todayRule(), guide.refundable());
		}
	}
}
