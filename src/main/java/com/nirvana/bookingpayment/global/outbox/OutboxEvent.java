package com.nirvana.bookingpayment.global.outbox;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.global.entity.BaseCreatedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 업무 데이터와 같은 트랜잭션에 기록하고 발행기가 Kafka로 보내는 이벤트. (BK-44)
@Getter
@Entity
@Table(name = "outboxEvents")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent extends BaseCreatedEntity {

	// 이벤트 탓으로 이 횟수만큼 보내지 못하면 FAILED로 둔다. Kafka에 닿지 못한 실패는 세지 않는다.
	static final int MAX_ATTEMPTS = 10;
	// 실패할 때마다 이 간격 × 실패 횟수만큼 뒤에 다시 보낸다(1분, 2분, ... 9분).
	static final Duration RETRY_DELAY = Duration.ofMinutes(1);
	private static final int LAST_ERROR_MAX_LENGTH = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// 받는 쪽의 중복 처리 키. 다시 보낼 때도 같은 값이다.
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID eventId;

	@Column(nullable = false, updatable = false, length = 50)
	private String aggregateType;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID aggregateUuid;

	@Column(nullable = false, updatable = false, length = 80)
	private String eventType;

	// Kafka 메시지 값으로 그대로 보내는 봉투 JSON.
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false)
	private String payload;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private OutboxStatus status;

	@Column(nullable = false)
	private int attemptCount;

	@Column(nullable = false)
	private LocalDateTime nextAttemptAt;

	@Column(length = LAST_ERROR_MAX_LENGTH)
	private String lastError;

	private LocalDateTime publishedAt;

	private OutboxEvent(UUID eventId, String aggregateType, UUID aggregateUuid, String eventType, String payload,
		LocalDateTime now) {
		this.eventId = eventId;
		this.aggregateType = aggregateType;
		this.aggregateUuid = aggregateUuid;
		this.eventType = eventType;
		this.payload = payload;
		this.status = OutboxStatus.PENDING;
		this.attemptCount = 0;
		this.nextAttemptAt = now;
	}

	// 바로 보낼 수 있는 PENDING 이벤트를 만든다.
	public static OutboxEvent pending(UUID eventId, String aggregateType, UUID aggregateUuid, String eventType,
		String payload, LocalDateTime now) {
		return new OutboxEvent(eventId, aggregateType, aggregateUuid, eventType, payload, now);
	}

	// Kafka 메시지 키. 같은 예약의 이벤트가 같은 파티션에서 순서대로 처리되게 한다.
	public String messageKey() {
		return aggregateUuid.toString();
	}

	public void markPublished(LocalDateTime now) {
		this.status = OutboxStatus.PUBLISHED;
		this.publishedAt = now;
	}

	// 실패 횟수를 올리고 다시 보낼 시각을 미룬다. 최대 횟수에 닿으면 FAILED로 둔다.
	public void recordFailure(String error, LocalDateTime now) {
		this.attemptCount++;
		this.lastError = truncate(error);
		if (attemptCount >= MAX_ATTEMPTS) {
			this.status = OutboxStatus.FAILED;
			return;
		}
		this.nextAttemptAt = now.plus(RETRY_DELAY.multipliedBy(attemptCount));
	}

	private static String truncate(String error) {
		if (error == null || error.length() <= LAST_ERROR_MAX_LENGTH) {
			return error;
		}
		return error.substring(0, LAST_ERROR_MAX_LENGTH);
	}
}
