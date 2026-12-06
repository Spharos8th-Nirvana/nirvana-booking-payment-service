package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;

import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 아웃박스 저장과 발행 대상 조회를 H2 메모리 DB로 확인한다. (BK-44)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import(JpaAuditingConfig.class)
class OutboxEventRepositoryTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 12, 0);

	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 저장하면_봉투_JSON과_생성_시각이_남는다() {
		String payload = "{\"eventType\":\"BookingPlaced\",\"schemaVersion\":1}";
		OutboxEvent saved = entityManager.persistFlushFind(
			OutboxEvent.pending(UUID.randomUUID(), "BOOKING", UUID.randomUUID(), "BookingPlaced", payload, NOW));

		assertThat(saved.getPayload()).contains("\"eventType\"", "BookingPlaced");
		assertThat(saved.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(saved.getCreatedAt()).isNotNull();
	}

	@Test
	void 보낼_시각이_된_PENDING만_오래된_순으로_한_묶음_읽는다() {
		OutboxEvent first = save(pending(NOW.minusMinutes(2)));
		OutboxEvent second = save(pending(NOW));
		save(pending(NOW.plusSeconds(1)));
		OutboxEvent published = pending(NOW.minusMinutes(5));
		published.markPublished(NOW);
		save(published);
		OutboxEvent third = save(pending(NOW.minusMinutes(1)));
		entityManager.clear();

		List<Long> due = outboxEventRepository
			.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(OutboxStatus.PENDING, NOW, Limit.of(100))
			.stream().map(OutboxEvent::getId).toList();
		List<Long> limited = outboxEventRepository
			.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(OutboxStatus.PENDING, NOW, Limit.of(2))
			.stream().map(OutboxEvent::getId).toList();

		assertThat(due).containsExactly(first.getId(), second.getId(), third.getId());
		assertThat(limited).containsExactly(first.getId(), second.getId());
	}

	private OutboxEvent save(OutboxEvent event) {
		return entityManager.persistFlushFind(event);
	}

	private static OutboxEvent pending(LocalDateTime nextAttemptAt) {
		return OutboxEvent.pending(UUID.randomUUID(), "BOOKING", UUID.randomUUID(), "BookingPlaced", "{}",
			nextAttemptAt);
	}
}
