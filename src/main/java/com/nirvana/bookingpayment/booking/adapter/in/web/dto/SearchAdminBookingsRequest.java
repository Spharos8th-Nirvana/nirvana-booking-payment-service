package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSearchCondition;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// 관리자 전체 예약 검색 조건. 글자 조건은 앞뒤 공백을 지우고, 비어 있으면 조건 없음이다. (BK-31)
public record SearchAdminBookingsRequest(
	@Size(max = SearchAdminBookingsRequest.BOOKING_NUMBER_MAX_LENGTH,
		message = "예약번호는 " + SearchAdminBookingsRequest.BOOKING_NUMBER_MAX_LENGTH + "자 이하로 입력해주세요.")
	String bookingNumber,
	@Size(max = SearchAdminBookingsRequest.TEMPLE_NAME_MAX_LENGTH,
		message = "사찰명은 " + SearchAdminBookingsRequest.TEMPLE_NAME_MAX_LENGTH + "자 이하로 입력해주세요.")
	String templeName,
	@Size(max = SearchAdminBookingsRequest.CONTACT_NAME_MAX_LENGTH,
		message = "예약자 이름은 " + SearchAdminBookingsRequest.CONTACT_NAME_MAX_LENGTH + "자 이하로 입력해주세요.")
	String contactName,
	BookingStatus status,
	@Min(value = 0, message = "page는 0 이상이어야 합니다.")
	Integer page,
	@Min(value = 1, message = "size는 1 이상이어야 합니다.")
	@Max(value = SearchAdminBookingsRequest.MAX_PAGE_SIZE,
		message = "size는 " + SearchAdminBookingsRequest.MAX_PAGE_SIZE + " 이하여야 합니다.")
	Integer size
) {

	// 글자 상한은 DDL 칸 길이(bookingNumber 30, templeGates.templeName 100, contactName 50)와 같다.
	static final int BOOKING_NUMBER_MAX_LENGTH = 30;
	static final int TEMPLE_NAME_MAX_LENGTH = 100;
	static final int CONTACT_NAME_MAX_LENGTH = 50;
	// 다른 목록 API와 같은 page·size 기본값과 상한이다.
	static final int MAX_PAGE_SIZE = 100;
	private static final int FIRST_PAGE = 0;
	private static final int DEFAULT_PAGE_SIZE = 20;

	public SearchAdminBookingsRequest {
		bookingNumber = trimToNull(bookingNumber);
		templeName = trimToNull(templeName);
		contactName = trimToNull(contactName);
		page = page == null ? FIRST_PAGE : page;
		size = size == null ? DEFAULT_PAGE_SIZE : size;
	}

	public AdminBookingSearchCondition toCondition() {
		return new AdminBookingSearchCondition(bookingNumber, templeName, contactName, status);
	}

	public Pageable toPageable() {
		return PageRequest.of(page, size);
	}

	private static String trimToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.strip();
	}
}
