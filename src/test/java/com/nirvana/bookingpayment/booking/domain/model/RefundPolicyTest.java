package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 체험일까지 남은 일수(한국 날짜)와 오늘 적용되는 환불 구간을 확인한다.
class RefundPolicyTest {

	private static final RefundRule FULL = new RefundRule(7, 100);
	private static final RefundRule HALF = new RefundRule(3, 50);
	private static final RefundPolicy POLICY = new RefundPolicy(List.of(HALF, FULL));
	private static final LocalDate START_DATE = LocalDate.of(2027, 1, 10);

	@Test
	void 남은_일수는_UTC_지금을_한국_날짜로_바꿔_센다() {
		// 2027-01-02T14:59Z는 한국 1월 2일 23:59, 15:00Z는 한국 1월 3일 00:00이다.
		assertThat(RefundPolicy.calculateDaysBeforeStart(START_DATE, LocalDateTime.of(2027, 1, 2, 14, 59)))
			.isEqualTo(8);
		assertThat(RefundPolicy.calculateDaysBeforeStart(START_DATE, LocalDateTime.of(2027, 1, 2, 15, 0)))
			.isEqualTo(7);
	}

	@Test
	void 체험일이_지났으면_남은_일수는_음수다() {
		assertThat(RefundPolicy.calculateDaysBeforeStart(START_DATE, LocalDateTime.of(2027, 1, 11, 0, 0)))
			.isEqualTo(-1);
	}

	@ParameterizedTest
	@CsvSource({"30, 100", "7, 100", "6, 50", "3, 50"})
	void 남은_일수가_들어가는_구간_중_일수가_가장_큰_구간을_고른다(long daysBeforeStart, int refundRate) {
		assertThat(POLICY.findRuleFor(daysBeforeStart)).get().extracting(RefundRule::refundRate)
			.isEqualTo(refundRate);
	}

	@ParameterizedTest
	@CsvSource({"2", "0", "-1"})
	void 어느_구간에도_들지_않으면_환불_불가_기간이다(long daysBeforeStart) {
		assertThat(POLICY.findRuleFor(daysBeforeStart)).isEmpty();
	}

	@ParameterizedTest
	@CsvSource({"7, 100", "4, 50", "2, 0", "0, 0", "-1, 0"})
	void 환불률은_적용_구간의_비율이고_환불_불가_기간이면_0이다(long daysBeforeStart, int refundRate) {
		assertThat(POLICY.findRefundRate(daysBeforeStart)).isEqualTo(refundRate);
	}

	@Test
	void 규정이_비어_있으면_항상_환불_불가다() {
		assertThat(new RefundPolicy(List.of()).findRuleFor(30)).isEmpty();
	}
}
