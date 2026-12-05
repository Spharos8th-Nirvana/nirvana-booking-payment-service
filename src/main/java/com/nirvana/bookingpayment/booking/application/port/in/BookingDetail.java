package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

// 예약 상세 화면 값. 환불 안내는 취소할 수 있는 예약에만 담고 금액은 실제 취소(BK-13)에서 계산한다. (BK-11)
public record BookingDetail(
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

	public static BookingDetail of(Booking booking, String templeName, LocalDate startDate,
		List<BookingParticipant> participants, List<BookingStatusHistory> histories, RefundGuide refundGuide) {
		return new BookingDetail(booking.getUuid(), booking.getBookingNumber(), templeName, booking.getProgramTitle(),
			startDate, booking.getAdultCount(), booking.getYouthCount(), booking.getTotalPrice(), booking.getStatus(),
			booking.getExpiresAt(), Contact.from(booking), participants.stream().map(Participant::from).toList(),
			histories.stream().map(StatusHistory::from).toList(), refundGuide);
	}

	// 예약자 스냅샷. (BK-03)
	public record Contact(String name, String phone, Integer age, Gender gender, ParticipantType type,
		String countryCode, String region, String email, String requestNote) {

		static Contact from(Booking booking) {
			return new Contact(booking.getContactName(), booking.getContactPhone(), booking.getContactAge(),
				booking.getContactGender(), booking.getContactType(), booking.getContactCountryCode(),
				booking.getContactRegion(), booking.getContactEmail(), booking.getRequestNote());
		}
	}

	public record Participant(boolean representative, String name, int age, Gender gender, String countryCode,
		String phone, String email, ParticipantType type, int price) {

		static Participant from(BookingParticipant participant) {
			return new Participant(participant.isRepresentative(), participant.getName(), participant.getAge(),
				participant.getGender(), participant.getCountryCode(), participant.getPhone(), participant.getEmail(),
				participant.getType(), participant.getPrice());
		}
	}

	// 변경 주체 UUID는 화면에 필요 없어 내보내지 않는다. (BK-45)
	public record StatusHistory(BookingStatus status, LocalDateTime createdAt, UpdateByType updateByType,
		String changeReason) {

		static StatusHistory from(BookingStatusHistory history) {
			return new StatusHistory(history.getStatus(), history.getCreatedAt(), history.getUpdateByType(),
				history.getChangeReason());
		}
	}

	// 저장된 규정과 오늘 적용 구간. todayRule이 null이면 환불 불가 기간이다.
	public record RefundGuide(List<RefundRule> rules, long daysBeforeStart, RefundRule todayRule) {

		public boolean refundable() {
			return todayRule != null;
		}
	}
}
