package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.booking.application.port.in.SyncRefundPolicyUseCase;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.global.event.EventTopics;
import com.nirvana.bookingpayment.global.kafka.ReceivedEvent;

import lombok.RequiredArgsConstructor;

// 사찰 환불 규정 변경 이벤트를 받아 policyReferences를 갱신한다. (BK-32, 통합본 27번)
@Component
@ConditionalOnProperty(name = "booking-payment.events.enabled", havingValue = "true")
@RequiredArgsConstructor
class RefundPolicyListener {

	private static final int MIN_DEADLINE_DAYS_BEFORE = 0;
	private static final int MIN_REFUND_RATE = 0;
	private static final int MAX_REFUND_RATE = 100;

	private final SyncRefundPolicyUseCase refundPolicies;

	// 봉투의 payload를 읽어 사본 갱신에 넘긴다. 레코드 키는 정책 묶음 UUID다. 다른 eventType은 무시한다. (K-09, K-15)
	@KafkaListener(topics = EventTopics.REFUND_POLICY,
		groupId = "${booking-payment.events.refund-policy-group:booking-refund-policy}")
	public void onRefundPolicyEvent(ConsumerRecord<String, String> record) {
		var event = ReceivedEvent.read(record.key(), record.value());
		if (!SyncRefundPolicyUseCase.CANCELLATION_POLICY_ACTIVATED.equals(event.eventType())) {
			return;
		}
		var payload = event.payload(Payload.class);
		event.requireKeyMatches(payload.policySetUuid());
		refundPolicies.sync(new SyncRefundPolicyUseCase.Command(event.eventId(), payload.templeUuid(),
			payload.policySetUuid(), payload.versionNo(), payload.toRefundRules(),
			LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
	}

	// CancellationPolicyActivated payload. 보내는 쪽은 규정 구간을 1개 이상 보낸다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Payload(UUID templeUuid, UUID policySetUuid, Integer versionNo, List<RulePayload> rules) {
		Payload {
			if (templeUuid == null || policySetUuid == null || versionNo == null || rules == null || rules.isEmpty()
				|| rules.contains(null)) {
				throw new IllegalArgumentException("CancellationPolicyActivated payload has a missing field");
			}
		}

		List<RefundRule> toRefundRules() {
			return rules.stream().map(rule -> new RefundRule(rule.deadlineDaysBefore(), rule.refundRate())).toList();
		}
	}

	// 규정 한 구간. 남은 일수는 0 이상, 환불률은 0~100(%)이다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	record RulePayload(Integer deadlineDaysBefore, Integer refundRate) {
		RulePayload {
			if (deadlineDaysBefore == null || refundRate == null) {
				throw new IllegalArgumentException("CancellationPolicyActivated rule has a missing field");
			}
			if (deadlineDaysBefore < MIN_DEADLINE_DAYS_BEFORE || refundRate < MIN_REFUND_RATE
				|| refundRate > MAX_REFUND_RATE) {
				throw new IllegalArgumentException("CancellationPolicyActivated rule is out of range");
			}
		}
	}
}
