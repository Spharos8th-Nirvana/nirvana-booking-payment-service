package com.nirvana.bookingpayment.global.outbox;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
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

import lombok.extern.slf4j.Slf4j;

// 보낼 시각이 된 아웃박스 이벤트를 예약 상태 토픽으로 보낸다. (BK-44, K-11)
// booking.outbox.dispatch.enabled=false면 빈을 만들지 않아 Kafka에 접속하지 않는다.
@Slf4j
@Component
@ConditionalOnBooleanProperty(name = "booking.outbox.dispatch.enabled", matchIfMissing = true)
public class OutboxEventDispatcher {

	private static final String DISPATCH_DELAY = "${booking.outbox.dispatch.fixed-delay:PT1S}";
	private static final String TOPIC = "${booking.outbox.topics.booking-lifecycle:nirvana.booking.booking-lifecycle}";
	// 한 번 실행에서 보내는 최대 이벤트 수. 나머지는 다음 실행에 보낸다.
	private static final int MAX_EVENTS_PER_RUN = 100;
	// 한 번 선점할 때 고르는 후보 수. 앞 후보를 다른 서버가 잠갔으면 다음 후보를 잠근다.
	private static final int CLAIM_CANDIDATES = 10;
	// 보낸 결과를 기다리는 시간. 프로듀서 최대 시간(max.block.ms + delivery.timeout.ms = 8초)보다 길게 둔다. (K-11)
	private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);

	private final OutboxEventRepository outboxEventRepository;
	private final KafkaTemplate<String, String> kafkaTemplate;
	private final TransactionTemplate transactionTemplate;
	private final String bookingLifecycleTopic;
	private final Clock clock;

	public OutboxEventDispatcher(OutboxEventRepository outboxEventRepository,
		KafkaTemplate<String, String> kafkaTemplate, TransactionTemplate transactionTemplate,
		@Value(TOPIC) String bookingLifecycleTopic, Clock clock) {
		this.outboxEventRepository = outboxEventRepository;
		this.kafkaTemplate = kafkaTemplate;
		this.transactionTemplate = transactionTemplate;
		this.bookingLifecycleTopic = bookingLifecycleTopic;
		this.clock = clock;
	}

	// 보낼 이벤트를 하나씩 선점해 보낸다. 보낼 것이 없거나 Kafka에 닿지 못하면 이번 실행을 멈춘다.
	@Scheduled(initialDelayString = DISPATCH_DELAY, fixedDelayString = DISPATCH_DELAY)
	public void dispatch() {
		try {
			for (int count = 0; count < MAX_EVENTS_PER_RUN; count++) {
				if (!Boolean.TRUE.equals(transactionTemplate.execute(status -> publishNext()))) {
					return;
				}
			}
		} catch (RuntimeException e) {
			log.warn("아웃박스 발행 실패, 다음 실행에 다시 시도한다.", e);
		}
	}

	// 한 트랜잭션에서 행 하나를 잠그고 보낸 결과까지 저장한다. 다음 행으로 넘어가도 되면 true다.
	// 후보는 잠그지 않고 고른 뒤 처음 잠기는 한 행만 쓴다. 정렬 쿼리에 바로 잠그면 읽은 행을 모두 잠근다. (K-11)
	private boolean publishNext() {
		LocalDateTime now = LocalDateTime.now(clock);
		return outboxEventRepository.findDueIds(now, CLAIM_CANDIDATES).stream()
			.map(id -> outboxEventRepository.findDueByIdForUpdate(id, now))
			.flatMap(Optional::stream)
			.findFirst()
			.map(this::publish)
			.orElse(false);
	}

	// 결과를 상태로 남긴다. Kafka에 닿지 못했으면 false를 돌려 이번 실행을 멈춘다.
	private boolean publish(OutboxEvent event) {
		Throwable failure = send(event);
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

	// 성공하면 null, 실패하면 원인을 돌려준다.
	private Throwable send(OutboxEvent event) {
		try {
			kafkaTemplate.send(bookingLifecycleTopic, event.messageKey(), event.getPayload())
				.get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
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
