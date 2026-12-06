package com.nirvana.bookingpayment.booking.adapter.out.redis;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldResult;

import lombok.extern.slf4j.Slf4j;

// 회차 남은 좌석을 Redis 키 booking:seats:{scheduleUuid}에 두고 Lua로 확인·차감한다. (BK-07)
// 꺼져 있거나 연결 실패 뒤 쉬는 동안은 Redis를 부르지 않고, Redis 오류는 경고만 남기고 DB 방식으로 넘긴다.
@Slf4j
@Component
public class RedisSeatHoldAdapter implements SeatHoldPort {

	private static final String KEY_PREFIX = "booking:seats:";
	private static final long SCRIPT_NOT_LOADED = -1L;
	private static final long SCRIPT_SOLD_OUT = 0L;
	private static final RedisScript<Long> HOLD_SCRIPT =
		RedisScript.of(new ClassPathResource("redis/seat-hold.lua"), Long.class);
	private static final RedisScript<Long> RELEASE_SCRIPT =
		RedisScript.of(new ClassPathResource("redis/seat-release.lua"), Long.class);

	private final StringRedisTemplate redisTemplate;
	private final boolean enabled;
	private final Duration ttl;
	private final Duration pauseAfterFailure;
	private final Clock clock;
	// 연결 실패 뒤 이 시각(epoch ms)까지는 Redis를 부르지 않는다. 요청들이 연결 시도 앞에서 줄 서지 않게 한다.
	private volatile long skipUntil;

	public RedisSeatHoldAdapter(StringRedisTemplate redisTemplate,
		@Value("${booking.seat-hold.redis.enabled:false}") boolean enabled,
		@Value("${booking.seat-hold.redis.ttl:PT10M}") Duration ttl,
		@Value("${booking.seat-hold.redis.pause-after-failure:PT30S}") Duration pauseAfterFailure, Clock clock) {
		this.redisTemplate = redisTemplate;
		this.enabled = enabled;
		this.ttl = ttl;
		this.pauseAfterFailure = pauseAfterFailure;
		this.clock = clock;
	}

	@Override
	public SeatHoldResult tryHold(UUID scheduleUuid, int headcount) {
		if (!usable()) {
			return SeatHoldResult.SKIPPED;
		}
		try {
			Long result = redisTemplate.execute(HOLD_SCRIPT, List.of(keyOf(scheduleUuid)), String.valueOf(headcount));
			return toHoldResult(result);
		} catch (QueryTimeoutException exception) {
			log.warn("좌석 선차감 응답 시간 초과, 차감됐을 수 있어 DB에서 좌석을 못 쓰면 되돌린다. scheduleUuid={}", scheduleUuid);
			return SeatHoldResult.UNCERTAIN;
		} catch (RedisConnectionFailureException exception) {
			pauseAfterConnectionFailure(exception);
			return SeatHoldResult.SKIPPED;
		} catch (DataAccessException exception) {
			log.warn("좌석 선차감 실패, DB 방식으로 진행한다. scheduleUuid={}, cause={}", scheduleUuid, exception.toString());
			return SeatHoldResult.SKIPPED;
		} catch (RuntimeException exception) {
			// 예상 밖 오류는 차감 여부를 모르니 UNCERTAIN으로 두어, 예약은 DB로 진행하고 실패하면 되돌린다.
			log.warn("좌석 선차감 중 예상 밖 오류. scheduleUuid={}", scheduleUuid, exception);
			return SeatHoldResult.UNCERTAIN;
		}
	}

	@Override
	public void loadRemainingSeats(UUID scheduleUuid, int remainingSeats) {
		if (!usable()) {
			return;
		}
		try {
			redisTemplate.opsForValue().setIfAbsent(keyOf(scheduleUuid), String.valueOf(remainingSeats), ttl);
		} catch (RedisConnectionFailureException exception) {
			pauseAfterConnectionFailure(exception);
		} catch (RuntimeException exception) {
			log.warn("남은 좌석 채우기 실패. scheduleUuid={}, cause={}", scheduleUuid, exception.toString());
		}
	}

	@Override
	public void release(UUID scheduleUuid, int headcount) {
		if (!usable()) {
			return;
		}
		try {
			redisTemplate.execute(RELEASE_SCRIPT, List.of(keyOf(scheduleUuid)), String.valueOf(headcount));
		} catch (RedisConnectionFailureException exception) {
			pauseAfterConnectionFailure(exception);
		} catch (RuntimeException exception) {
			// 되돌리기 실패가 예약 결과나 원래 예외를 덮지 않게 삼킨다.
			log.warn("좌석 되돌리기 실패, 키 만료 뒤 DB 값으로 다시 채운다. scheduleUuid={}, headcount={}, cause={}",
				scheduleUuid, headcount, exception.toString());
		}
	}

	// 켜져 있고 연결 실패 뒤 쉬는 시간이 지났으면 true.
	private boolean usable() {
		return enabled && clock.millis() >= skipUntil;
	}

	// 연결 실패를 기록하고 정해진 시간 동안 Redis를 부르지 않게 한다.
	private void pauseAfterConnectionFailure(RedisConnectionFailureException exception) {
		skipUntil = clock.millis() + pauseAfterFailure.toMillis();
		log.warn("Redis 연결 실패, {} 동안 좌석 선차감 없이 DB 방식으로 진행한다. cause={}", pauseAfterFailure,
			exception.toString());
	}

	private SeatHoldResult toHoldResult(Long result) {
		if (result == null || result == SCRIPT_NOT_LOADED) {
			return SeatHoldResult.NOT_LOADED;
		}
		return result == SCRIPT_SOLD_OUT ? SeatHoldResult.SOLD_OUT : SeatHoldResult.HELD;
	}

	private String keyOf(UUID scheduleUuid) {
		return KEY_PREFIX + scheduleUuid;
	}
}
