package com.nirvana.bookingpayment.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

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

// 발행기가 이벤트를 보내고 결과를 상태로 남기는지, 끄면 만들어지지 않는지 확인한다. Kafka·Repository는 가짜(Mock)다. (BK-44)
@ExtendWith(MockitoExtension.class)
class OutboxEventDispatcherTest {

	private static final String TOPIC = "nirvana.booking.booking-lifecycle";
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
	private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);

	@Mock
	private OutboxEventRepository outboxEventRepository;
	@Mock
	private KafkaTemplate<String, String> kafkaTemplate;
	private OutboxEventDispatcher dispatcher;

	@BeforeEach
	void setUp() {
		dispatcher = new OutboxEventDispatcher(outboxEventRepository, kafkaTemplate, TOPIC, CLOCK);
	}

	@Test
	void 예약_UUID를_키로_본문을_그대로_보내고_PUBLISHED로_바꾼다() {
		OutboxEvent event = bookingPlaced("{\"eventType\":\"BookingPlaced\"}");
		givenDue(event);
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		verify(kafkaTemplate).send(TOPIC, event.getAggregateUuid().toString(), "{\"eventType\":\"BookingPlaced\"}");
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getPublishedAt()).isEqualTo(NOW);
		verify(outboxEventRepository).save(event);
	}

	@Test
	void 보내지_못한_이벤트는_시도_횟수와_오류를_남기고_다음_이벤트는_보낸다() {
		OutboxEvent failing = bookingPlaced("{\"n\":1}");
		OutboxEvent next = bookingPlaced("{\"n\":2}");
		givenDue(failing, next);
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
	void Kafka에_닿지_못하면_PENDING_그대로_두고_이번_실행을_멈춘다() {
		OutboxEvent first = bookingPlaced("{\"n\":1}");
		OutboxEvent rest = bookingPlaced("{\"n\":2}");
		givenDue(first, rest);
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}")))
			.willReturn(CompletableFuture.failedFuture(new TimeoutException("2000 ms 동안 메타데이터를 받지 못했다")));

		dispatcher.dispatch();

		assertThat(first.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(first.getAttemptCount()).isZero();
		assertThat(first.getNextAttemptAt()).isEqualTo(NOW);
		assertThat(first.getLastError()).isNull();
		verify(kafkaTemplate, never()).send(anyString(), anyString(), eq("{\"n\":2}"));
		verify(outboxEventRepository, never()).save(any());
	}

	@Test
	void 닿지_못해_멈춘_이벤트는_다음_실행에_다시_보낸다() {
		OutboxEvent event = bookingPlaced("{\"n\":1}");
		givenDue(event);
		given(kafkaTemplate.send(anyString(), anyString(), anyString()))
			.willReturn(CompletableFuture.failedFuture(new TimeoutException("브로커 없음")))
			.willReturn(sent());

		dispatcher.dispatch();
		dispatcher.dispatch();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getAttemptCount()).isZero();
	}

	@Test
	void 이벤트를_읽지_못해도_예외를_밖으로_던지지_않는다() {
		given(outboxEventRepository.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(any(), any(), any()))
			.willThrow(new IllegalStateException("DB 연결 실패"));

		dispatcher.dispatch();

		verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
	}

	@Test
	void 발행기를_끄면_빈을_만들지_않고_기본값은_켜져_있다() {
		ApplicationContextRunner runner = new ApplicationContextRunner()
			.withBean(OutboxEventRepository.class, () -> mock(OutboxEventRepository.class))
			.withBean(KafkaTemplate.class, () -> mock(KafkaTemplate.class))
			.withBean(Clock.class, () -> CLOCK)
			.withUserConfiguration(OutboxEventDispatcher.class);

		runner.withPropertyValues("booking.outbox.dispatch.enabled=false")
			.run(context -> assertThat(context).doesNotHaveBean(OutboxEventDispatcher.class));
		runner.run(context -> assertThat(context).hasSingleBean(OutboxEventDispatcher.class));
	}

	private void givenDue(OutboxEvent... events) {
		given(outboxEventRepository.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(eq(OutboxStatus.PENDING),
			eq(NOW), any())).willReturn(List.of(events));
	}

	private static CompletableFuture<SendResult<String, String>> sent() {
		return CompletableFuture.completedFuture(null);
	}

	private static OutboxEvent bookingPlaced(String payload) {
		return OutboxEvent.pending(UUID.randomUUID(), "BOOKING", UUID.randomUUID(), "BookingPlaced", payload, NOW);
	}
}
