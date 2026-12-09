package com.nirvana.bookingpayment.booking.adapter.out.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldResult;

// 가짜 Redis 템플릿으로 켜고 끄기, 스크립트 결과 해석, Redis 오류 시 DB 방식으로 넘기는지 확인한다. (BK-07)
class RedisSeatHoldAdapterTest {

	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final String KEY = "booking:seats:" + SCHEDULE_UUID;
	private static final Duration TTL = Duration.ofMinutes(10);
	private static final Duration PAUSE = Duration.ofSeconds(30);
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC);

	private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);

	@Test
	void 꺼져_있으면_Redis를_부르지_않고_SKIPPED다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, false, TTL, PAUSE, CLOCK);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		adapter.loadRemainingSeats(SCHEDULE_UUID, 5);
		adapter.release(SCHEDULE_UUID, 1);

		verifyNoInteractions(redisTemplate);
	}

	@Test
	void 스크립트_결과가_1이면_HELD_0이면_SOLD_OUT_마이너스1이면_NOT_LOADED다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), eq(List.of(KEY)), eq("2")))
			.willReturn(1L, 0L, -1L);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 2)).isEqualTo(SeatHoldResult.HELD);
		assertThat(adapter.tryHold(SCHEDULE_UUID, 2)).isEqualTo(SeatHoldResult.SOLD_OUT);
		assertThat(adapter.tryHold(SCHEDULE_UUID, 2)).isEqualTo(SeatHoldResult.NOT_LOADED);
	}

	@Test
	void Redis에_닿지_못하면_SKIPPED로_DB_방식에_맡긴다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new RedisConnectionFailureException("connection refused"));

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
	}

	@Test
	void 되돌리기가_Redis_오류로_실패해도_예외를_던지지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new RedisConnectionFailureException("connection refused"));

		assertThatCode(() -> adapter.release(SCHEDULE_UUID, 1)).doesNotThrowAnyException();
	}

	@Test
	void 남은_좌석_키를_지운다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);

		adapter.evictRemainingSeats(SCHEDULE_UUID);

		verify(redisTemplate).delete(KEY);
	}

	@Test
	void 꺼져_있으면_남은_좌석_키를_지우지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, false, TTL, PAUSE, CLOCK);

		adapter.evictRemainingSeats(SCHEDULE_UUID);

		verifyNoInteractions(redisTemplate);
	}

	@Test
	void 남은_좌석_키_지우기가_Redis_오류로_실패해도_예외를_던지지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.delete(KEY)).willThrow(new RedisConnectionFailureException("connection refused"));

		assertThatCode(() -> adapter.evictRemainingSeats(SCHEDULE_UUID)).doesNotThrowAnyException();
	}

	@SuppressWarnings("unchecked")
	@Test
	void 남은_좌석은_값이_없을_때만_유지_시간과_함께_채운다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		ValueOperations<String, String> valueOperations = mock(ValueOperations.class);
		given(redisTemplate.opsForValue()).willReturn(valueOperations);

		adapter.loadRemainingSeats(SCHEDULE_UUID, 7);

		verify(valueOperations).setIfAbsent(KEY, "7", TTL);
	}

	@Test
	void 응답_시간이_초과되면_차감됐을_수_있어_UNCERTAIN이다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new QueryTimeoutException("Redis command timed out"));

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.UNCERTAIN);
	}

	@Test
	void 예상_밖_오류도_예약을_막지_않고_UNCERTAIN이다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new IllegalStateException("unexpected"));

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.UNCERTAIN);
	}

	@Test
	void 되돌리기에서_예상_밖_오류가_나도_예외를_던지지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new IllegalStateException("unexpected"));

		assertThatCode(() -> adapter.release(SCHEDULE_UUID, 1)).doesNotThrowAnyException();
	}

	@Test
	void 연결에_실패하면_쉬는_시간_동안_Redis를_부르지_않고_지나면_다시_부른다() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-07T00:00:00Z"));
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, clock);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new RedisConnectionFailureException("connection refused"))
			.willReturn(1L);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		clock.advance(PAUSE.minusSeconds(1));
		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		adapter.release(SCHEDULE_UUID, 1);
		verify(redisTemplate, times(1)).execute(any(RedisScript.class), anyList(), any());

		clock.advance(Duration.ofSeconds(1));
		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.HELD);
		verify(redisTemplate, times(2)).execute(any(RedisScript.class), anyList(), any());
	}

	@Test
	void 응답_시간_초과가_3번_이어지면_쉬는_시간_동안_Redis를_부르지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new QueryTimeoutException("Redis command timed out"));

		adapter.tryHold(SCHEDULE_UUID, 1);
		adapter.tryHold(SCHEDULE_UUID, 1);
		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.UNCERTAIN);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		verify(redisTemplate, times(3)).execute(any(RedisScript.class), anyList(), any());
	}

	@Test
	void 성공_응답이_오면_연속_시간_초과_횟수를_처음부터_센다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		QueryTimeoutException timeout = new QueryTimeoutException("Redis command timed out");
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(timeout, timeout)
			.willReturn(1L)
			.willThrow(timeout, timeout)
			.willReturn(1L);

		adapter.tryHold(SCHEDULE_UUID, 1);
		adapter.tryHold(SCHEDULE_UUID, 1);
		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.HELD);
		adapter.tryHold(SCHEDULE_UUID, 1);
		adapter.tryHold(SCHEDULE_UUID, 1);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.HELD);
	}

	@Test
	void 예상_밖_오류가_나면_쉬는_시간_동안_Redis를_부르지_않고_지나면_다시_부른다() {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-07T00:00:00Z"));
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, clock);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new IllegalStateException("unexpected"))
			.willReturn(1L);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.UNCERTAIN);
		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		verify(redisTemplate, times(1)).execute(any(RedisScript.class), anyList(), any());

		clock.advance(PAUSE);
		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.HELD);
	}

	@Test
	void 되돌리기에서_예상_밖_오류가_나도_잠시_Redis를_부르지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new IllegalStateException("unexpected"));

		adapter.release(SCHEDULE_UUID, 1);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		verify(redisTemplate, times(1)).execute(any(RedisScript.class), anyList(), any());
	}

	@SuppressWarnings("unchecked")
	@Test
	void 남은_좌석_채우기에서_예상_밖_오류가_나도_예외_없이_잠시_Redis를_부르지_않는다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		ValueOperations<String, String> valueOperations = mock(ValueOperations.class);
		given(redisTemplate.opsForValue()).willReturn(valueOperations);
		given(valueOperations.setIfAbsent(KEY, "7", TTL)).willThrow(new IllegalStateException("unexpected"));

		assertThatCode(() -> adapter.loadRemainingSeats(SCHEDULE_UUID, 7)).doesNotThrowAnyException();

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.SKIPPED);
		verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
	}

	@Test
	void Redis_명령_오류는_쉬지_않고_다음_요청에서_다시_부른다() {
		RedisSeatHoldAdapter adapter = new RedisSeatHoldAdapter(redisTemplate, true, TTL, PAUSE, CLOCK);
		given(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
			.willThrow(new RedisSystemException("ERR", new IllegalStateException("script error")))
			.willReturn(1L);

		adapter.release(SCHEDULE_UUID, 1);

		assertThat(adapter.tryHold(SCHEDULE_UUID, 1)).isEqualTo(SeatHoldResult.HELD);
	}

	// 테스트 안에서 시각을 앞으로 옮길 수 있는 Clock.
	private static final class MutableClock extends Clock {

		private Instant now;

		private MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}
}
