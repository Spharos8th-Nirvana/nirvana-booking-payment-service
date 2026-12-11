package com.nirvana.bookingpayment.booking.adapter.in.web.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 운영자 사찰 예약 검색 조건의 정리(공백·기본값)와 필수·길이·날짜 범위·페이지 검증을 Validator로 확인한다. (BK-21)
class SearchOperatorBookingsRequestTest {

	private static final UUID TEMPLE_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final LocalDate FEB_1 = LocalDate.of(2027, 2, 1);
	private static final LocalDate FEB_28 = LocalDate.of(2027, 2, 28);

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
		var request = new SearchOperatorBookingsRequest(TEMPLE_UUID, " 템플 ", " ", "", FEB_1, FEB_28,
			BookingStatus.CANCELED, null, null);

		assertThat(validator.validate(request)).isEmpty();
		assertThat(request.toCondition()).isEqualTo(new OperatorBookingSearchCondition(TEMPLE_UUID, "템플", null,
			null, FEB_1, FEB_28, BookingStatus.CANCELED));
		assertThat(request.toPageable()).isEqualTo(PageRequest.of(0, 20));
	}

	@Test
	void 사찰이_없으면_templeUuid로_막는다() {
		var request = new SearchOperatorBookingsRequest(null, null, null, null, null, null, null, null, null);

		assertThat(validator.validate(request)).extracting(violation -> violation.getPropertyPath().toString())
			.containsExactly("templeUuid");
	}

	@Test
	void 글자_조건이_DDL_칸_길이를_넘으면_필드별로_막는다() {
		var request = new SearchOperatorBookingsRequest(TEMPLE_UUID, "가".repeat(151), "B".repeat(31),
			"가".repeat(51), null, null, null, 0, 100);

		assertThat(validator.validate(request)).extracting(violation -> violation.getPropertyPath().toString())
			.containsExactlyInAnyOrder("programTitle", "bookingNumber", "contactName");
	}

	@Test
	void 날짜_종료일이_시작일보다_앞이면_막고_같으면_받는다() {
		var reversed = new SearchOperatorBookingsRequest(TEMPLE_UUID, null, null, null, FEB_28, FEB_1, null, null,
			null);
		var sameDay = new SearchOperatorBookingsRequest(TEMPLE_UUID, null, null, null, FEB_1, FEB_1, null, null, null);

		assertThat(validator.validate(reversed)).extracting(ConstraintViolation::getMessage)
			.containsExactly("체험 날짜 종료일은 시작일과 같거나 뒤여야 합니다.");
		assertThat(validator.validate(sameDay)).isEmpty();
	}

	@Test
	void page가_음수거나_size가_범위를_벗어나면_막는다() {
		var request = new SearchOperatorBookingsRequest(TEMPLE_UUID, null, null, null, null, null, null, -1, 101);

		assertThat(validator.validate(request)).extracting(violation -> violation.getPropertyPath().toString())
			.containsExactlyInAnyOrder("page", "size");
	}
}
