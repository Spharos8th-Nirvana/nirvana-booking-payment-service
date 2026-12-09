package com.nirvana.bookingpayment.global.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.List;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.kafka.listener.MessageListenerContainer;

class KafkaErrorHandlerConfigTest {

	private static final String GROUP = "booking-payment-confirmation";

	private final ConsumerRecord<String, String> record = new ConsumerRecord<>("nirvana.payment.payment-succeeded", 2,
		7L, "booking", "{\"eventId\":\"e1\",\"eventType\":\"PaymentSucceeded\"}");
	private ConsumerRecordRecoverer deadLetter;
	private DefaultErrorHandler errorHandler;

	@BeforeEach
	void setUp() {
		deadLetter = mock(ConsumerRecordRecoverer.class);
		errorHandler = KafkaErrorHandlerConfig.errorHandler(deadLetter,
			KafkaErrorHandlerConfig.retryBackOff(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(60), Duration.ofMinutes(10)));
	}

	@Test
	void 형식_오류는_재시도하지_않고_바로_DLT로_보낸다() {
		fail(record, new InvalidEventException("invalid"));

		verify(deadLetter).accept(same(record), any());
	}

	@Test
	void 업무상_처리할_수_없는_이벤트는_재시도하지_않고_바로_DLT로_보낸다() {
		fail(record, new UnprocessableEventException("refund rejected"));

		verify(deadLetter).accept(same(record), any());
	}

	@Test
	void 일시_오류는_바로_DLT로_보내지_않고_다시_시도한다() {
		// 다시 받도록 오프셋을 되돌리라는 신호로 예외를 던진다.
		assertThatThrownBy(() -> fail(record, new CannotAcquireLockException("db down")))
			.hasMessageContaining("Record in retry");

		verify(deadLetter, never()).accept(any(), any());
	}

	@Test
	void 값이_JSON이_아니어도_DLT로_보낸다() {
		var broken = new ConsumerRecord<String, String>("nirvana.payment.payment-succeeded", 0, 1L, null, "{not json");

		fail(broken, new InvalidEventException("invalid"));

		verify(deadLetter).accept(same(broken), any());
	}

	@Test
	void DLT는_컨슈머_그룹_이름이고_원본과_같은_파티션이다() {
		var failure = new ListenerExecutionFailedException("listener failed", GROUP, new InvalidEventException("x"));

		assertThat(KafkaErrorHandlerConfig.deadLetterTopic(record, failure))
			.isEqualTo(new TopicPartition("nirvana.dlt.booking-payment-confirmation", 2));
	}

	private void fail(ConsumerRecord<String, String> failed, Exception cause) {
		errorHandler.handleRemaining(new ListenerExecutionFailedException("listener failed", GROUP, cause),
			List.of(failed), mock(Consumer.class), mock(MessageListenerContainer.class));
	}
}
