package com.nirvana.bookingpayment.booking.adapter.out.redis;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;
import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldResult;

import lombok.extern.slf4j.Slf4j;

// 회차 남은 좌석을 Redis 키 booking:seats:{scheduleUuid}에 두고 Lua로 확인·차감한다. (BK-07)
// 꺼져 있으면 Redis를 부르지 않고, Redis 오류는 경고만 남기고 DB 방식으로 넘긴다.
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

	public RedisSeatHoldAdapter(StringRedisTemplate redisTemplate,
		@Value("${booking.seat-hold.redis.enabled:false}") boolean enabled,
		@Value("${booking.seat-hold.redis.ttl:PT10M}") Duration ttl) {
		this.redisTemplate = redisTemplate;
		this.enabled = enabled;
		this.ttl = ttl;
	}

	@Override
	public SeatHoldResult tryHold(UUID scheduleUuid, int headcount) {
		if (!enabled) {
			return SeatHoldResult.SKIPPED;
		}
		try {
			Long result = redisTemplate.execute(HOLD_SCRIPT, List.of(keyOf(scheduleUuid)), String.valueOf(headcount));
			return toHoldResult(result);
		} catch (QueryTimeoutException exception) {
			log.warn("좌석 선차감 응답 시간 초과, 차감됐을 수 있어 DB에서 좌석을 못 쓰면 되돌린다. scheduleUuid={}", scheduleUuid);
			return SeatHoldResult.UNCERTAIN;
		} catch (DataAccessException exception) {
			log.warn("좌석 선차감 실패, DB 방식으로 진행한다. scheduleUuid={}, cause={}", scheduleUuid, exception.toString());
			return SeatHoldResult.SKIPPED;
		}
	}

	@Override
	public void loadRemainingSeats(UUID scheduleUuid, int remainingSeats) {
		if (!enabled) {
			return;
		}
		try {
			redisTemplate.opsForValue().setIfAbsent(keyOf(scheduleUuid), String.valueOf(remainingSeats), ttl);
		} catch (DataAccessException exception) {
			log.warn("남은 좌석 채우기 실패. scheduleUuid={}, cause={}", scheduleUuid, exception.toString());
		}
	}

	@Override
	public void release(UUID scheduleUuid, int headcount) {
		if (!enabled) {
			return;
		}
		try {
			redisTemplate.execute(RELEASE_SCRIPT, List.of(keyOf(scheduleUuid)), String.valueOf(headcount));
		} catch (DataAccessException exception) {
			log.warn("좌석 되돌리기 실패, 키 만료 뒤 DB 값으로 다시 채운다. scheduleUuid={}, headcount={}, cause={}",
				scheduleUuid, headcount, exception.toString());
		}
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
