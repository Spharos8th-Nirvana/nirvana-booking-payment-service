package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import com.nirvana.bookingpayment.booking.application.port.in.BookingContact;

// 예약자 연락처 전체(이름·전화·이메일). (BK-22)
public record BookingContactResponse(String name, String phone, String email) {

	public static BookingContactResponse from(BookingContact contact) {
		return new BookingContactResponse(contact.name(), contact.phone(), contact.email());
	}
}
