package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 운영자 사찰 예약 검색 조건. 글자 조건은 앞뒤 공백을 지우고, 비어 있으면 조건 없음이다. 날짜는 체험 시작일(한국 날짜)이다. (BK-21, BK-23)
public record SearchOperatorBookingsRequest(
	@NotNull(message = "사찰을 선택해주세요.")
	UUID templeUuid,
	@Size(max = SearchOperatorBookingsRequest.PROGRAM_TITLE_MAX_LENGTH,
		message = "프로그램명은 " + SearchOperatorBookingsRequest.PROGRAM_TITLE_MAX_LENGTH + "자 이하로 입력해주세요.")
	String programTitle,
	@Size(max = SearchOperatorBookingsRequest.BOOKING_NUMBER_MAX_LENGTH,
		message = "예약번호는 " + SearchOperatorBookingsRequest.BOOKING_NUMBER_MAX_LENGTH + "자 이하로 입력해주세요.")
	String bookingNumber,
	@Size(max = SearchOperatorBookingsRequest.CONTACT_NAME_MAX_LENGTH,
		message = "예약자 이름은 " + SearchOperatorBookingsRequest.CONTACT_NAME_MAX_LENGTH + "자 이하로 입력해주세요.")
	String contactName,
	LocalDate startDateFrom,
	LocalDate startDateTo,
	BookingStatus status,
	@Min(value = 0, message = "page는 0 이상이어야 합니다.")
	Integer page,
	@Min(value = 1, message = "size는 1 이상이어야 합니다.")
	@Max(value = SearchOperatorBookingsRequest.MAX_PAGE_SIZE,
		message = "size는 " + SearchOperatorBookingsRequest.MAX_PAGE_SIZE + " 이하여야 합니다.")
	Integer size
) {

	// 글자 상한은 DDL 칸 길이(programTitle 150, bookingNumber 30, contactName 50)와 같다.
	static final int PROGRAM_TITLE_MAX_LENGTH = 150;
	static final int BOOKING_NUMBER_MAX_LENGTH = 30;
	static final int CONTACT_NAME_MAX_LENGTH = 50;
	// 관리자 예약 목록과 같은 page·size 기본값과 상한이다.
	static final int MAX_PAGE_SIZE = 100;
	private static final int FIRST_PAGE = 0;
	private static final int DEFAULT_PAGE_SIZE = 20;

	public SearchOperatorBookingsRequest {
		programTitle = trimToNull(programTitle);
		bookingNumber = trimToNull(bookingNumber);
		contactName = trimToNull(contactName);
		page = page == null ? FIRST_PAGE : page;
		size = size == null ? DEFAULT_PAGE_SIZE : size;
	}

	@Schema(hidden = true)
	@AssertTrue(message = "체험 날짜 종료일은 시작일과 같거나 뒤여야 합니다.")
	public boolean isStartDateRangeOrdered() {
		return startDateFrom == null || startDateTo == null || !startDateTo.isBefore(startDateFrom);
	}

	public OperatorBookingSearchCondition toCondition() {
		return new OperatorBookingSearchCondition(templeUuid, programTitle, bookingNumber, contactName, startDateFrom,
			startDateTo, status);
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
