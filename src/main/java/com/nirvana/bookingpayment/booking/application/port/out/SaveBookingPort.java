package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDateTime;
import java.util.List;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsAgreement;

// 예약과 자식 행(참가자·약관 동의·상태 이력) 저장 포트.
public interface SaveBookingPort {

	Booking save(Booking booking);

	void saveParticipants(List<BookingParticipant> participants);

	void saveTermsAgreements(List<BookingTermsAgreement> agreements);

	void saveStatusHistory(BookingStatusHistory history);

	void saveBookingPlaced(Booking booking, LocalDateTime occurredAt);
}
