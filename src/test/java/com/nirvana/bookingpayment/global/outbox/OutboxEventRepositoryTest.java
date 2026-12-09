package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

import tools.jackson.databind.json.JsonMapper;

// 아웃박스 저장, 발행 대상 조회, 트랜잭션 밖 기록 거절을 H2 메모리 DB로 확인한다. (BK-44)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, OutboxEventRecorder.class, OutboxEventRepositoryTest.RecorderConfig.class})
class OutboxEventRepositoryTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 12, 0);

	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private OutboxEventRecorder outboxEventRecorder;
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
	void 보낼_시각이_된_PENDING_중_가장_오래된_행_하나를_읽는다() {
		save(pending(NOW.plusSeconds(1)));
		OutboxEvent published = pending(NOW.minusMinutes(5));
		published.markPublished(NOW);
		save(published);
		OutboxEvent oldest = save(pending(NOW.minusMinutes(2)));
		save(pending(NOW));
		entityManager.clear();

		assertThat(outboxEventRepository.findNextDueForUpdate(NOW)).get()
			.extracting(OutboxEvent::getId).isEqualTo(oldest.getId());
	}

	@Test
	void 보낼_시각이_된_PENDING이_없으면_비어_있다() {
		save(pending(NOW.plusSeconds(1)));
		entityManager.clear();

		assertThat(outboxEventRepository.findNextDueForUpdate(NOW)).isEmpty();
	}

	@Test
	void 같은_예약의_앞선_PENDING이_재시도_대기_중이면_뒤_이벤트를_보내지_않는다() {
		UUID bookingUuid = UUID.randomUUID();
		OutboxEvent earlier = save(OutboxEvent.pending(UUID.randomUUID(), "BOOKING", bookingUuid,
			"BookingPlaced", "{}", NOW.plusSeconds(10)));
		OutboxEvent later = save(OutboxEvent.pending(UUID.randomUUID(), "BOOKING", bookingUuid,
			"BookingCanceled", "{}", NOW));
		OutboxEvent otherBooking = save(pending(NOW));
		entityManager.clear();

		assertThat(outboxEventRepository.findNextDueForUpdate(NOW)).get()
			.extracting(OutboxEvent::getId).isEqualTo(otherBooking.getId());

		var sent = entityManager.find(OutboxEvent.class, earlier.getId());
		sent.markPublished(NOW.plusSeconds(10));
		entityManager.flush();

		assertThat(outboxEventRepository.findNextDueForUpdate(NOW.plusSeconds(10))).get()
			.extracting(OutboxEvent::getId).isEqualTo(later.getId());
	}

	@Test
	void 보낼_시각이_된_PENDING의_id를_오래된_순으로_정한_수만큼_읽는다() {
		save(pending(NOW.plusSeconds(1)));
		OutboxEvent published = pending(NOW.minusMinutes(5));
		published.markPublished(NOW);
		save(published);
		OutboxEvent first = save(pending(NOW.minusMinutes(2)));
		OutboxEvent second = save(pending(NOW));
		save(pending(NOW));
		entityManager.clear();

		assertThat(outboxEventRepository.findDueIds(NOW, 2)).containsExactly(first.getId(), second.getId());
	}

	@Test
	void 후보_id는_같은_예약의_앞선_PENDING이_남아_있으면_뒤_이벤트를_빼고_읽는다() {
		UUID bookingUuid = UUID.randomUUID();
		save(OutboxEvent.pending(UUID.randomUUID(), "BOOKING", bookingUuid, "BookingPlaced", "{}",
			NOW.plusSeconds(10)));
		save(OutboxEvent.pending(UUID.randomUUID(), "BOOKING", bookingUuid, "BookingCanceled", "{}", NOW));
		OutboxEvent otherBooking = save(pending(NOW));
		entityManager.clear();

		assertThat(outboxEventRepository.findDueIds(NOW, 10)).containsExactly(otherBooking.getId());
	}

	@Test
	void 후보_행은_아직_보낼_PENDING일_때만_읽는다() {
		OutboxEvent due = save(pending(NOW));
		OutboxEvent waiting = save(pending(NOW.plusSeconds(1)));
		OutboxEvent published = pending(NOW);
		published.markPublished(NOW);
		published = save(published);
		entityManager.clear();

		assertThat(outboxEventRepository.findDueByIdForUpdate(due.getId(), NOW)).get()
			.extracting(OutboxEvent::getId).isEqualTo(due.getId());
		assertThat(outboxEventRepository.findDueByIdForUpdate(waiting.getId(), NOW)).isEmpty();
		assertThat(outboxEventRepository.findDueByIdForUpdate(published.getId(), NOW)).isEmpty();
	}

	@Test
	void 트랜잭션_안에서_기록하면_PENDING이_남는다() {
		UUID bookingUuid = UUID.randomUUID();

		outboxEventRecorder.record("BOOKING", bookingUuid, "BookingPlaced", new SamplePayload(bookingUuid));
		entityManager.flush();
		entityManager.clear();

		assertThat(outboxEventRepository.findAll()).singleElement().satisfies(event -> {
			assertThat(event.getAggregateUuid()).isEqualTo(bookingUuid);
			assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
			assertThat(event.getCreatedAt()).isNotNull();
		});
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 트랜잭션_밖에서_기록하면_실패한다() {
		UUID bookingUuid = UUID.randomUUID();

		assertThatThrownBy(() -> outboxEventRecorder.record("BOOKING", bookingUuid, "BookingPlaced",
			new SamplePayload(bookingUuid)))
			.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(outboxEventRepository.count()).isZero();
	}

	private OutboxEvent save(OutboxEvent event) {
		return entityManager.persistFlushFind(event);
	}

	private static OutboxEvent pending(LocalDateTime nextAttemptAt) {
		return OutboxEvent.pending(UUID.randomUUID(), "BOOKING", UUID.randomUUID(), "BookingPlaced", "{}",
			nextAttemptAt);
	}

	private record SamplePayload(UUID bookingUuid) {
	}

	@TestConfiguration
	static class RecorderConfig {

		@Bean
		JsonMapper jsonMapper() {
			return JsonMapper.builder().build();
		}

		@Bean
		Clock clock() {
			return Clock.systemUTC();
		}
	}
}
