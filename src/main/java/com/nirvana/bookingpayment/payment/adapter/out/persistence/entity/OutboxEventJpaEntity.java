package com.nirvana.bookingpayment.payment.adapter.out.persistence.entity;

import java.time.LocalDateTime;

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

// 발행기가 aggregateUuid를 Kafka 메시지 키로 쓴다. 예약별 순서를 지키려고 결제 이벤트도 bookingUuid를 넣는다.
@Entity
@Table(catalog = "nirvana_payment", name = "outboxEvents")
public class OutboxEventJpaEntity extends BaseCreatedEntity {

	static final String AGGREGATE_TYPE = "PAYMENT";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false, unique = true, length = 36, columnDefinition = "CHAR(36)")
	private String eventId;

	@Column(nullable = false, updatable = false, length = 50)
	private String aggregateType;

	@Column(nullable = false, updatable = false, length = 36, columnDefinition = "CHAR(36)")
	private String aggregateUuid;

	@Column(nullable = false, updatable = false, length = 80)
	private String eventType;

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

	@Column(length = 500)
	private String lastError;

	private LocalDateTime publishedAt;

	protected OutboxEventJpaEntity() {
	}

	public OutboxEventJpaEntity(String eventId, String eventType, String aggregateUuid, String payload,
		LocalDateTime now) {
		this.eventId = eventId;
		this.aggregateType = AGGREGATE_TYPE;
		this.aggregateUuid = aggregateUuid;
		this.eventType = eventType;
		this.payload = payload;
		this.status = OutboxStatus.PENDING;
		this.nextAttemptAt = now;
	}

	public Long getId() {
		return id;
	}

	public String getAggregateUuid() {
		return aggregateUuid;
	}

	public String getEventType() {
		return eventType;
	}

	public String getPayload() {
		return payload;
	}

	public void markPublished(LocalDateTime now) {
		status = OutboxStatus.PUBLISHED;
		publishedAt = now;
		lastError = null;
	}

	public void scheduleRetry(LocalDateTime nextAttemptAt, String error) {
		attemptCount++;
		this.nextAttemptAt = nextAttemptAt;
		lastError = error;
	}

	public boolean recordNotificationPublishFailure(LocalDateTime now, String error) {
		int failureCount = attemptCount + 1;
		scheduleRetry(now.plusSeconds(Math.min(300, 1L << Math.min(failureCount, 9))), error);
		if (failureCount >= 10) {
			status = OutboxStatus.FAILED;
			return true;
		}
		return false;
	}

	enum OutboxStatus {
		PENDING, PUBLISHED, FAILED
	}
}
