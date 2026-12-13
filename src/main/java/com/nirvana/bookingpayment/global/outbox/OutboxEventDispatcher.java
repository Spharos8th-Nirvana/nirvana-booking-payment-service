package com.nirvana.bookingpayment.global.outbox;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;

import lombok.extern.slf4j.Slf4j;

// 보낼 시각이 된 아웃박스 이벤트를 묶음으로 잠가 예약 상태 토픽으로 보낸다. (BK-44, K-11)
// booking.outbox.dispatch.enabled=false면 빈을 만들지 않아 Kafka에 접속하지 않는다.
@Slf4j
@Component
@ConditionalOnBooleanProperty(name = "booking.outbox.dispatch.enabled", matchIfMissing = true)
public class OutboxEventDispatcher {

	private static final String DISPATCH_DELAY = "${booking.outbox.dispatch.fixed-delay:PT1S}";
	private static final String BATCH_SIZE = "${booking.outbox.dispatch.batch-size:100}";
	private static final String TOPIC = "${booking.outbox.topics.booking-lifecycle:nirvana.booking.booking-lifecycle}";
	// 한 번 실행에서 쉬지 않고 이어 보내는 최대 묶음 수. 이벤트가 계속 들어와도 실행이 끝나게 한다.
	private static final int MAX_BATCHES_PER_RUN = 50;
	// 후보는 묶음 크기의 이 배수만큼 고른다. 다른 서버가 앞 후보를 잠갔어도 뒤 후보로 묶음을 채운다.
	private static final int CANDIDATE_FACTOR = 2;
	// 묶음 전체의 결과를 기다리는 시간. 프로듀서 최대 시간(max.block.ms + delivery.timeout.ms = 8초)보다 길게 둔다. (K-11)
	private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);

	private final OutboxEventRepository outboxEventRepository;
	private final KafkaTemplate<String, String> kafkaTemplate;
	private final TransactionTemplate transactionTemplate;
	private final String bookingLifecycleTopic;
	private final int batchSize;
	private final Clock clock;

	public OutboxEventDispatcher(OutboxEventRepository outboxEventRepository,
		KafkaTemplate<String, String> kafkaTemplate, TransactionTemplate transactionTemplate,
		@Value(TOPIC) String bookingLifecycleTopic, @Value(BATCH_SIZE) int batchSize, Clock clock) {
		Assert.isTrue(batchSize > 0, "booking.outbox.dispatch.batch-size는 1 이상이어야 한다.");
		this.outboxEventRepository = outboxEventRepository;
		this.kafkaTemplate = kafkaTemplate;
		this.transactionTemplate = transactionTemplate;
		this.bookingLifecycleTopic = bookingLifecycleTopic;
		this.batchSize = batchSize;
		this.clock = clock;
	}

	// 묶음이 꽉 차면 쉬지 않고 다음 묶음을 보낸다. 덜 찼거나 Kafka에 닿지 못하면 이번 실행을 멈춘다.
	@Scheduled(initialDelayString = DISPATCH_DELAY, fixedDelayString = DISPATCH_DELAY)
	public void dispatch() {
		try {
			for (int count = 0; count < MAX_BATCHES_PER_RUN; count++) {
				if (!Boolean.TRUE.equals(transactionTemplate.execute(status -> publishBatch()))) {
					return;
				}
			}
		} catch (RuntimeException e) {
			log.warn("아웃박스 발행 실패, 다음 실행에 다시 시도한다.", e);
		}
	}

	// 한 트랜잭션에서 묶음을 잠그고 보낸 결과까지 저장한다. 묶음이 꽉 찼고 Kafka에 닿았으면 true다.
	// 결과를 저장할 때까지 PENDING으로 잠가 두므로 같은 예약의 다음 이벤트는 후보에 오르지 않는다.
	private boolean publishBatch() {
		List<OutboxEvent> batch = claimBatch(LocalDateTime.now(clock));
		if (batch.isEmpty()) {
			return false;
		}
		boolean reachable = recordResults(sendAll(batch));
		return reachable && batch.size() == batchSize;
	}

	// 후보는 잠그지 않고 고른 뒤 아직 보낼 행만 기본키로 잠근다. 정렬 쿼리에 바로 잠그면 읽은 행을 모두 잠근다. (K-11)
	private List<OutboxEvent> claimBatch(LocalDateTime now) {
		List<Long> candidateIds = outboxEventRepository.findDueIds(now, batchSize * CANDIDATE_FACTOR);
		if (candidateIds.isEmpty()) {
			return List.of();
		}
		return outboxEventRepository.findDueByIdsForUpdate(candidateIds, now, batchSize);
	}

	// 응답을 기다리지 않고 id 순으로 보낸다. Kafka에 닿지 못한 것이 바로 보이면 남은 것은 보내지 않는다.
	private Map<OutboxEvent, CompletableFuture<?>> sendAll(List<OutboxEvent> batch) {
		Map<OutboxEvent, CompletableFuture<?>> sends = new LinkedHashMap<>();
		for (OutboxEvent event : batch) {
			CompletableFuture<?> sending = send(event);
			sends.put(event, sending);
			if (sending.isCompletedExceptionally() && isUnreachable(failureOf(sending))) {
				break;
			}
		}
		return sends;
	}

	private CompletableFuture<?> send(OutboxEvent event) {
		try {
			return kafkaTemplate.send(bookingLifecycleTopic, event.messageKey(), event.getPayload());
		} catch (RuntimeException e) {
			return CompletableFuture.failedFuture(e);
		}
	}

	// 묶음 전체에 한 번의 기한을 두고 결과를 차례로 상태에 남긴다. Kafka에 닿지 못한 것이 있으면 false다.
	private boolean recordResults(Map<OutboxEvent, CompletableFuture<?>> sends) {
		long deadline = System.nanoTime() + SEND_TIMEOUT.toNanos();
		boolean reachable = true;
		for (Map.Entry<OutboxEvent, CompletableFuture<?>> sent : sends.entrySet()) {
			reachable &= recordResult(sent.getKey(), await(sent.getValue(), deadline));
		}
		return reachable;
	}

	// 결과를 상태로 남긴다. Kafka에 닿지 못했으면 PENDING 그대로 두고 false를 돌려준다.
	private boolean recordResult(OutboxEvent event, Throwable failure) {
		if (failure == null) {
			event.markPublished(LocalDateTime.now(clock));
			outboxEventRepository.save(event);
			return true;
		}
		if (isUnreachable(failure)) {
			log.warn("Kafka에 닿지 못해 아웃박스 발행을 멈춘다. eventId={}, cause={}", event.getEventId(), describe(failure));
			return false;
		}
		event.recordFailure(describe(failure), LocalDateTime.now(clock));
		outboxEventRepository.save(event);
		logFailure(event);
		return true;
	}

	// 성공하면 null, 실패하거나 기한이 지나면 원인을 돌려준다.
	private static Throwable await(CompletableFuture<?> sending, long deadline) {
		try {
			sending.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
			return null;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return e;
		} catch (ExecutionException e) {
			return e.getCause() == null ? e : e.getCause();
		} catch (TimeoutException | RuntimeException e) {
			return e;
		}
	}

	private static Throwable failureOf(CompletableFuture<?> failed) {
		return failed.handle((result, failure) -> failure).join();
	}

	// 실패를 남긴다. 더는 보내지 않는 FAILED는 사람이 확인하도록 ERROR로 남긴다. (K-11)
	private static void logFailure(OutboxEvent event) {
		if (event.getStatus() == OutboxStatus.FAILED) {
			log.error("아웃박스 이벤트 발행 포기(FAILED). eventId={}, eventType={}, attemptCount={}, lastError={}",
				event.getEventId(), event.getEventType(), event.getAttemptCount(), event.getLastError());
			return;
		}
		log.warn("아웃박스 이벤트 발행 실패. eventId={}, eventType={}, attemptCount={}, nextAttemptAt={}, lastError={}",
			event.getEventId(), event.getEventType(), event.getAttemptCount(), event.getNextAttemptAt(),
			event.getLastError());
	}

	// 시간 초과(브로커에 닿지 못함)나 중단은 이벤트 탓이 아니라 시도 횟수에 넣지 않는다.
	private static boolean isUnreachable(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof org.apache.kafka.common.errors.TimeoutException
				|| cause instanceof TimeoutException || cause instanceof InterruptedException) {
				return true;
			}
		}
		return false;
	}

	private static String describe(Throwable failure) {
		Throwable cause = NestedExceptionUtils.getMostSpecificCause(failure);
		return cause.getClass().getSimpleName() + ": " + cause.getMessage();
	}
}
