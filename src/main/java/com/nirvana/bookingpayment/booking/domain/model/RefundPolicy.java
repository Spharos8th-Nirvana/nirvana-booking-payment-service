package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// 예약에 저장한 취소·환불 규정. 오늘 적용되는 구간을 고른다. (BK-11, BK-32)
public record RefundPolicy(List<RefundRule> rules) {

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
	private static final int NO_REFUND_RATE = 0;

	public RefundPolicy {
		rules = List.copyOf(rules);
	}

	// 체험 날짜는 한국 날짜라 지금(UTC)도 한국 날짜로 바꿔 센다. 지났으면 음수다.
	public static long calculateDaysBeforeStart(LocalDate startDate, LocalDateTime nowUtc) {
		LocalDate koreaToday = nowUtc.atOffset(ZoneOffset.UTC).atZoneSameInstant(KOREA).toLocalDate();
		return ChronoUnit.DAYS.between(koreaToday, startDate);
	}

	// 남은 일수로 들어가는 구간 중 기한이 가장 이른(일수가 큰) 구간이다. 없으면 환불 불가 기간이다.
	public Optional<RefundRule> findRuleFor(long daysBeforeStart) {
		return rules.stream()
			.filter(rule -> rule.appliesTo(daysBeforeStart))
			.max(Comparator.comparingInt(RefundRule::deadlineDaysBefore));
	}

	// 남은 일수에 적용되는 환불률(%)이다. 환불 불가 기간이면 0이다. (BK-13)
	public int findRefundRate(long daysBeforeStart) {
		return findRuleFor(daysBeforeStart).map(RefundRule::refundRate).orElse(NO_REFUND_RATE);
	}
}
