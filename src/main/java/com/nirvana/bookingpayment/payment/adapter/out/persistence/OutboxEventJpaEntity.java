package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.time.LocalDateTime;

import com.nirvana.bookingpayment.global.entity.BaseCreatedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// aggregateUuid에 bookingUuid를 넣어 Kafka 메시지 키로 쓴다. 같은 예약의 이벤트가 순서대로 처리된다.
@Entity
@Table(catalog = "nirvana_payment", name = "outboxEvents")
class OutboxEventJpaEntity extends BaseCreatedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 36, columnDefinition = "CHAR(36)")
	private String eventId;

	@Column(nullable = false, length = 100)
	private String eventType;

	@Column(nullable = false, length = 36, columnDefinition = "CHAR(36)")
	private String aggregateUuid;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String payload;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private OutboxStatus status;

	private LocalDateTime publishedAt;

	protected OutboxEventJpaEntity() {
	}

	OutboxEventJpaEntity(String eventId, String eventType, String aggregateUuid, String payload) {
		this.eventId = eventId;
		this.eventType = eventType;
		this.aggregateUuid = aggregateUuid;
		this.payload = payload;
		this.status = OutboxStatus.PENDING;
	}

	enum OutboxStatus {
		PENDING, PUBLISHED
	}
}
