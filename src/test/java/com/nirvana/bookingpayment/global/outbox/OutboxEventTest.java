package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 아웃박스 이벤트의 상태 규칙(발행 성공, 2^n초 재시도, 10번째 실패 FAILED, 오류 길이)을 확인한다. (BK-44, K-11)
class OutboxEventTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 12, 0);
	private static final UUID BOOKING_UUID = UUID.randomUUID();

	@Test
	void 새_이벤트는_바로_보낼_수_있는_PENDING이고_키는_예약_UUID다() {
		OutboxEvent event = pendingEvent();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getAttemptCount()).isZero();
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW);
		assertThat(event.messageKey()).isEqualTo(BOOKING_UUID.toString());
	}

	@Test
	void 보내면_PUBLISHED와_보낸_시각을_남긴다() {
		OutboxEvent event = pendingEvent();

		event.markPublished(NOW.plusSeconds(3));

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getPublishedAt()).isEqualTo(NOW.plusSeconds(3));
	}

	@Test
	void 실패하면_횟수를_올리고_2의_n제곱초_뒤로_미룬다() {
		OutboxEvent event = pendingEvent();

		event.recordFailure("첫 실패", NOW);
		assertThat(event.getAttemptCount()).isEqualTo(1);
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(2));

		event.recordFailure("두 번째 실패", NOW);
		assertThat(event.getAttemptCount()).isEqualTo(2);
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(4));
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getLastError()).isEqualTo("두 번째 실패");
	}

	@ParameterizedTest
	@CsvSource({"1, 2", "2, 4", "3, 8", "5, 32", "8, 256", "9, 300"})
	void 다시_보낼_간격은_2의_n제곱초이고_300초를_넘지_않는다(int attemptCount, long expectedSeconds) {
		assertThat(OutboxEvent.retryDelay(attemptCount)).isEqualTo(Duration.ofSeconds(expectedSeconds));
	}

	@Test
	void 아홉_번째_실패는_300초_뒤에_다시_보낸다() {
		OutboxEvent event = pendingEvent();

		for (int attempt = 1; attempt <= 9; attempt++) {
			event.recordFailure("실패", NOW);
		}

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(300));
	}

	@Test
	void 열_번째_실패하면_FAILED다() {
		OutboxEvent event = pendingEvent();

		for (int attempt = 1; attempt < OutboxEvent.MAX_ATTEMPTS; attempt++) {
			event.recordFailure("실패", NOW);
		}
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);

		event.recordFailure("마지막 실패", NOW);
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
		assertThat(event.getAttemptCount()).isEqualTo(OutboxEvent.MAX_ATTEMPTS);
	}

	@Test
	void 오류_내용은_500자까지만_남긴다() {
		OutboxEvent event = pendingEvent();

		event.recordFailure("가".repeat(600), NOW);

		assertThat(event.getLastError()).hasSize(500);
	}

	private static OutboxEvent pendingEvent() {
		return OutboxEvent.pending(UUID.randomUUID(), "BOOKING", BOOKING_UUID, "BookingPlaced", "{}", NOW);
	}
}
