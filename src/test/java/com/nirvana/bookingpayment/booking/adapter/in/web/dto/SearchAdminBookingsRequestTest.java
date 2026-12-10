package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSearchCondition;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 관리자 전체 예약 검색 조건의 정리(공백·기본값)와 길이·페이지 검증을 Validator로 확인한다. (BK-31)
class SearchAdminBookingsRequestTest {

	private static ValidatorFactory factory;
	private static Validator validator;

	@BeforeAll
	static void setUp() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void tearDown() {
		factory.close();
	}

	@Test
	void 글자_조건은_앞뒤_공백을_지우고_비어_있으면_조건_없음이다() {
		var request = new SearchAdminBookingsRequest("  BK2027 ", " ", "", BookingStatus.CONFIRMED, null, null);

		assertThat(validator.validate(request)).isEmpty();
		assertThat(request.toCondition())
			.isEqualTo(new AdminBookingSearchCondition("BK2027", null, null, BookingStatus.CONFIRMED));
	}

	@Test
	void page와_size가_없으면_0과_20이다() {
		var request = new SearchAdminBookingsRequest(null, null, null, null, null, null);

		assertThat(request.toPageable()).isEqualTo(PageRequest.of(0, 20));
	}

	@Test
	void 글자_조건은_DDL_칸_길이까지_받는다() {
		var request = new SearchAdminBookingsRequest("B".repeat(30), "가".repeat(100), "가".repeat(50), null, 0,
			100);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void 글자_조건이_DDL_칸_길이를_넘으면_필드별로_막는다() {
		var request = new SearchAdminBookingsRequest("B".repeat(31), "가".repeat(101), "가".repeat(51), null, null,
			null);

		assertThat(validator.validate(request)).extracting(this::fieldOf)
			.containsExactlyInAnyOrder("bookingNumber", "templeName", "contactName");
	}

	@Test
	void 길이는_공백을_지운_값으로_잰다() {
		var request = new SearchAdminBookingsRequest(" " + "B".repeat(30) + " ", null, null, null, null, null);

		assertThat(validator.validate(request)).isEmpty();
	}

	@Test
	void page가_음수이거나_size가_1에서_100을_벗어나면_막는다() {
		assertThat(validator.validate(new SearchAdminBookingsRequest(null, null, null, null, -1, 20)))
			.extracting(this::fieldOf).containsExactly("page");
		assertThat(validator.validate(new SearchAdminBookingsRequest(null, null, null, null, 0, 0)))
			.extracting(this::fieldOf).containsExactly("size");
		assertThat(validator.validate(new SearchAdminBookingsRequest(null, null, null, null, 0, 101)))
			.extracting(this::fieldOf).containsExactly("size");
	}

	private String fieldOf(ConstraintViolation<SearchAdminBookingsRequest> violation) {
		return violation.getPropertyPath().toString();
	}
}
