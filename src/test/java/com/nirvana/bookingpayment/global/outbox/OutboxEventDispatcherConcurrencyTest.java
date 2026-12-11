package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.nirvana.bookingpayment.support.MySqlContainerConfig;

// 실제 MySQL에서 발행기 두 개가 동시에 돌아도 같은 이벤트를 한 번만 보내는지 확인한다. Docker가 없으면 건너뛴다. (BK-44, K-11)
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
	"spring.jpa.hibernate.ddl-auto=none",
	"booking.outbox.dispatch.enabled=false",
	"booking-payment.events.enabled=false",
	"INTERNAL_TOKEN_SECRET=concurrency-test-internal-token-secret"})
@ActiveProfiles("test")
@Import(MySqlContainerConfig.class)
class OutboxEventDispatcherConcurrencyTest {

	private static final int EVENT_COUNT = 20;
	private static final String TOPIC = "nirvana.booking.booking-lifecycle";
	// 두 발행기가 겹쳐 돌도록 전송 한 번에 걸리는 시간.
	private static final long SEND_MILLIS = 100;
	// 한 발행기가 이벤트를 모두 잠그지 않도록 작게 둔다.
	private static final int BATCH_SIZE = 5;

	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private Clock clock;

	@AfterEach
	void tearDown() {
		outboxEventRepository.deleteAll();
	}

	@Test
	void 발행기_두_개가_동시에_돌아도_이벤트마다_한_번씩만_보낸다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		IntStream.range(0, EVENT_COUNT).forEach(i -> outboxEventRepository.save(OutboxEvent.pending(UUID.randomUUID(),
			"BOOKING", UUID.randomUUID(), "BookingPlaced", payload(i), now)));
		Queue<String> firstSent = new ConcurrentLinkedQueue<>();
		Queue<String> secondSent = new ConcurrentLinkedQueue<>();

		runTogether(dispatcherRecordingTo(firstSent), dispatcherRecordingTo(secondSent));

		List<String> allSent = IntStream.range(0, EVENT_COUNT).mapToObj(i -> payload(i)).toList();
		assertThat(concat(firstSent, secondSent)).hasSize(EVENT_COUNT).containsExactlyInAnyOrderElementsOf(allSent);
		assertThat(firstSent).isNotEmpty();
		assertThat(secondSent).isNotEmpty();
		assertThat(outboxEventRepository.findAll())
			.allSatisfy(event -> assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED));
	}

	private void runTogether(OutboxEventDispatcher first, OutboxEventDispatcher second) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<?> firstRun = executor.submit(() -> awaitAndDispatch(start, first));
			Future<?> secondRun = executor.submit(() -> awaitAndDispatch(start, second));
			start.countDown();
			firstRun.get();
			secondRun.get();
		} finally {
			executor.shutdownNow();
		}
	}

	private static void awaitAndDispatch(CountDownLatch start, OutboxEventDispatcher dispatcher) {
		try {
			start.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return;
		}
		dispatcher.dispatch();
	}

	// 보낸 본문을 기록하는 가짜 Kafka로 발행기를 만든다.
	@SuppressWarnings("unchecked")
	private OutboxEventDispatcher dispatcherRecordingTo(Queue<String> sent) {
		KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willAnswer(invocation -> {
			Thread.sleep(SEND_MILLIS);
			sent.add(invocation.getArgument(2));
			return CompletableFuture.<SendResult<String, String>>completedFuture(null);
		});
		return new OutboxEventDispatcher(outboxEventRepository, kafkaTemplate, transactionTemplate, TOPIC, BATCH_SIZE,
			clock);
	}

	// MySQL JSON 칸은 저장할 때 공백을 맞추므로 읽어 온 모양 그대로 쓴다.
	private static String payload(int number) {
		return "{\"n\": " + number + "}";
	}

	private static List<String> concat(Queue<String> first, Queue<String> second) {
		return Stream.concat(first.stream(), second.stream()).toList();
	}
}
