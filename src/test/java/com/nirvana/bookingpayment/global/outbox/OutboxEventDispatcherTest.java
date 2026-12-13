package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 발행기가 묶음을 보내고 결과를 상태로 남기는지, 끄면 만들어지지 않는지 확인한다. Kafka·Repository·트랜잭션은 가짜(Mock)다. (BK-44)
@ExtendWith(MockitoExtension.class)
class OutboxEventDispatcherTest {

	private static final String TOPIC = "nirvana.booking.booking-lifecycle";
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
	private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
	private static final int BATCH_SIZE = 2;
	private static final List<Long> CANDIDATE_IDS = List.of(1L, 2L, 3L, 4L);

	@Mock
	private OutboxEventRepository outboxEventRepository;
	@Mock
	private KafkaTemplate<String, String> kafkaTemplate;
	@Mock
	private PlatformTransactionManager transactionManager;
	private OutboxEventDispatcher dispatcher;

	@BeforeEach
	void setUp() {
		dispatcher = new OutboxEventDispatcher(outboxEventRepository, kafkaTemplate,
			new TransactionTemplate(transactionManager), TOPIC, BATCH_SIZE, CLOCK);
	}

	@Test
	void 예약_UUID를_키로_본문을_그대로_보내고_PUBLISHED로_바꾼다() {
		OutboxEvent event = bookingPlaced("{\"eventType\":\"BookingPlaced\"}");
		givenBatches(List.of(event));
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		verify(kafkaTemplate).send(TOPIC, event.getAggregateUuid().toString(), "{\"eventType\":\"BookingPlaced\"}");
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getPublishedAt()).isEqualTo(NOW);
		verify(outboxEventRepository).save(event);
	}

	@Test
	void 후보는_묶음_크기의_두_배만큼_고르고_묶음_크기만큼_잠근다() {
		givenBatches(List.of(bookingPlaced("{\"n\":1}")));
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		verify(outboxEventRepository).findDueIds(NOW, BATCH_SIZE * 2);
		verify(outboxEventRepository).findDueByIdsForUpdate(CANDIDATE_IDS, NOW, BATCH_SIZE);
	}

	@Test
	void 묶음을_모두_보낸_뒤에_결과를_기다린다() {
		OutboxEvent first = bookingPlaced("{\"n\":1}");
		OutboxEvent second = bookingPlaced("{\"n\":2}");
		givenBatches(List.of(first, second), List.of());
		AtomicInteger sendCount = new AtomicInteger();
		List<Integer> sendCountAtWait = new CopyOnWriteArrayList<>();
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willAnswer(invocation -> {
			sendCount.incrementAndGet();
			return new CompletableFuture<SendResult<String, String>>() {
				@Override
				public SendResult<String, String> get(long timeout, TimeUnit unit) {
					sendCountAtWait.add(sendCount.get());
					return null;
				}
			};
		});

		dispatcher.dispatch();

		assertThat(sendCountAtWait).containsExactly(2, 2);
		assertThat(first.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(second.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
	}

	@Test
	void 묶음이_꽉_차면_쉬지_않고_다음_묶음을_보내고_덜_차면_멈춘다() {
		givenBatches(List.of(bookingPlaced("{\"n\":1}"), bookingPlaced("{\"n\":2}")),
			List.of(bookingPlaced("{\"n\":3}"), bookingPlaced("{\"n\":4}")),
			List.of(bookingPlaced("{\"n\":5}")),
			List.of(bookingPlaced("{\"n\":6}")));
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		// 꽉 찬 묶음 2개 + 덜 찬 묶음 1개. 남은 묶음은 다음 실행에 보낸다.
		verify(transactionManager, times(3)).getTransaction(any());
		verify(transactionManager, times(3)).commit(any());
		verify(kafkaTemplate, times(5)).send(anyString(), anyString(), anyString());
	}

	@Test
	void 묶음_일부가_실패하면_그_이벤트만_시도_횟수를_남기고_나머지는_PUBLISHED로_바꾼다() {
		OutboxEvent failing = bookingPlaced("{\"n\":1}");
		OutboxEvent next = bookingPlaced("{\"n\":2}");
		givenBatches(List.of(failing, next), List.of());
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}")))
			.willReturn(CompletableFuture.failedFuture(new KafkaException("메시지가 너무 크다")));
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":2}"))).willReturn(sent());

		dispatcher.dispatch();

		assertThat(failing.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(failing.getAttemptCount()).isEqualTo(1);
		assertThat(failing.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(2));
		assertThat(failing.getLastError()).contains("메시지가 너무 크다");
		assertThat(next.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		verify(outboxEventRepository, times(2)).save(any());
	}

	@Test
	void 열_번째_실패는_FAILED로_둔다() {
		OutboxEvent event = bookingPlaced("{\"n\":1}");
		for (int attempt = 1; attempt < OutboxEvent.MAX_ATTEMPTS; attempt++) {
			event.recordFailure("이전 실패", NOW);
		}
		givenBatches(List.of(event));
		given(kafkaTemplate.send(anyString(), anyString(), anyString()))
			.willReturn(CompletableFuture.failedFuture(new KafkaException("메시지가 너무 크다")));

		dispatcher.dispatch();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
		assertThat(event.getAttemptCount()).isEqualTo(OutboxEvent.MAX_ATTEMPTS);
	}

	@Test
	void Kafka에_닿지_못하면_남은_이벤트는_보내지_않고_PENDING_그대로_두고_멈춘다() {
		OutboxEvent first = bookingPlaced("{\"n\":1}");
		OutboxEvent rest = bookingPlaced("{\"n\":2}");
		givenBatches(List.of(first, rest), List.of(bookingPlaced("{\"n\":3}")));
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}")))
			.willReturn(CompletableFuture.failedFuture(new TimeoutException("2000 ms 동안 메타데이터를 받지 못했다")));

		dispatcher.dispatch();

		assertThat(first.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(first.getAttemptCount()).isZero();
		assertThat(first.getNextAttemptAt()).isEqualTo(NOW);
		assertThat(first.getLastError()).isNull();
		verify(kafkaTemplate, never()).send(anyString(), anyString(), eq("{\"n\":2}"));
		verify(kafkaTemplate, never()).send(anyString(), anyString(), eq("{\"n\":3}"));
		verify(outboxEventRepository, never()).save(any());
	}

	@Test
	void 기다리는_중에_Kafka에_닿지_못한_이벤트만_PENDING으로_두고_다음_묶음은_보내지_않는다() {
		OutboxEvent first = bookingPlaced("{\"n\":1}");
		OutboxEvent timedOut = bookingPlaced("{\"n\":2}");
		givenBatches(List.of(first, timedOut), List.of(bookingPlaced("{\"n\":3}")));
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}"))).willReturn(sent());
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":2}")))
			.willReturn(CompletableFuture.supplyAsync(() -> {
				throw new TimeoutException("6000 ms 안에 전달하지 못했다");
			}));

		dispatcher.dispatch();

		assertThat(first.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(timedOut.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(timedOut.getAttemptCount()).isZero();
		verify(outboxEventRepository).save(first);
		verify(kafkaTemplate, never()).send(anyString(), anyString(), eq("{\"n\":3}"));
	}

	@Test
	void 닿지_못해_멈춘_이벤트는_다음_실행에_다시_보낸다() {
		OutboxEvent event = bookingPlaced("{\"n\":1}");
		givenBatches(List.of(event), List.of(event));
		given(kafkaTemplate.send(anyString(), anyString(), anyString()))
			.willReturn(CompletableFuture.failedFuture(new TimeoutException("브로커 없음")))
			.willReturn(sent());

		dispatcher.dispatch();
		dispatcher.dispatch();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getAttemptCount()).isZero();
	}

	@Test
	void send가_예외를_던져도_그_이벤트의_실패로_남기고_나머지는_보낸다() {
		OutboxEvent failing = bookingPlaced("{\"n\":1}");
		OutboxEvent next = bookingPlaced("{\"n\":2}");
		givenBatches(List.of(failing, next), List.of());
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}")))
			.willThrow(new KafkaException("직렬화 실패"));
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":2}"))).willReturn(sent());

		dispatcher.dispatch();

		assertThat(failing.getAttemptCount()).isEqualTo(1);
		assertThat(next.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
	}

	@Test
	void 이벤트를_읽지_못해도_예외를_밖으로_던지지_않는다() {
		given(outboxEventRepository.findDueIds(any(), anyInt())).willThrow(new IllegalStateException("DB 연결 실패"));

		dispatcher.dispatch();

		verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
	}

	@Test
	void 후보를_모두_다른_발행기가_잠갔으면_보내지_않고_멈춘다() {
		given(outboxEventRepository.findDueIds(eq(NOW), anyInt())).willReturn(CANDIDATE_IDS);
		given(outboxEventRepository.findDueByIdsForUpdate(anyList(), eq(NOW), anyInt())).willReturn(List.of());

		dispatcher.dispatch();

		verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
		verify(transactionManager, times(1)).commit(any());
	}

	@Test
	void 발행기를_끄면_빈을_만들지_않고_기본값은_켜져_있다() {
		ApplicationContextRunner runner = new ApplicationContextRunner()
			.withBean(OutboxEventRepository.class, () -> mock(OutboxEventRepository.class))
			.withBean(KafkaTemplate.class, () -> mock(KafkaTemplate.class))
			.withBean(TransactionTemplate.class, OutboxEventDispatcherTest::transactionTemplate)
			.withBean(Clock.class, () -> CLOCK)
			.withUserConfiguration(OutboxEventDispatcher.class);

		runner.withPropertyValues("booking.outbox.dispatch.enabled=false")
			.run(context -> assertThat(context).doesNotHaveBean(OutboxEventDispatcher.class));
		runner.run(context -> assertThat(context).hasSingleBean(OutboxEventDispatcher.class));
	}

	// 후보 조회와 묶음 잠금이 주어진 묶음을 차례로 돌려주고, 다 돌려준 뒤에는 후보가 없게 한다.
	@SafeVarargs
	private void givenBatches(List<OutboxEvent>... batches) {
		Queue<List<OutboxEvent>> due = new ArrayDeque<>(List.of(batches));
		given(outboxEventRepository.findDueIds(eq(NOW), anyInt()))
			.willAnswer(invocation -> due.isEmpty() ? List.of() : CANDIDATE_IDS);
		given(outboxEventRepository.findDueByIdsForUpdate(eq(CANDIDATE_IDS), eq(NOW), anyInt()))
			.willAnswer(invocation -> due.poll());
	}

	private static TransactionTemplate transactionTemplate() {
		return new TransactionTemplate(mock(PlatformTransactionManager.class));
	}

	private static CompletableFuture<SendResult<String, String>> sent() {
		return CompletableFuture.completedFuture(null);
	}

	private static OutboxEvent bookingPlaced(String payload) {
		return OutboxEvent.pending(UUID.randomUUID(), "BOOKING", UUID.randomUUID(), "BookingPlaced", payload, NOW);
	}
}
