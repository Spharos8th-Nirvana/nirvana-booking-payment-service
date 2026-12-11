package com.nirvana.bookingpayment.booking.application.port.in;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 예약자 연락처 전체. 운영자가 상세에서 '보기'를 눌렀을 때만 준다. (BK-22)
public record BookingContact(String name, String phone, String email) {

	public static BookingContact from(Booking booking) {
		return new BookingContact(booking.getContactName(), booking.getContactPhone(), booking.getContactEmail());
	}
}
