package com.nirvana.bookingpayment.global.kafka;

import java.time.Duration;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.kafka.support.KafkaUtils;
import org.springframework.util.backoff.ExponentialBackOff;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 모든 @KafkaListener의 소비 실패 규칙. 형식 오류·처리 불가는 바로, 일시 오류는 재시도 후 nirvana.dlt.{그룹}으로 보낸다. (K-15, K-16)
@Slf4j
@Configuration(proxyBeanMethods = false)
public class KafkaErrorHandlerConfig {

	static final String DLT_PREFIX = "nirvana.dlt.";
	// 재시도 간격: 1초부터 2배씩, 최대 60초, 누적 10분. 테스트에서는 짧게 바꿀 수 있다. (K-15)
	private static final String INITIAL_INTERVAL = "${booking-payment.events.retry.initial-interval:PT1S}";
	private static final String MULTIPLIER = "${booking-payment.events.retry.multiplier:2.0}";
	private static final String MAX_INTERVAL = "${booking-payment.events.retry.max-interval:PT60S}";
	private static final String MAX_ELAPSED_TIME = "${booking-payment.events.retry.max-elapsed-time:PT10M}";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	// Boot가 기본 리스너 컨테이너에 붙이는 오류 처리기. 리스너를 추가해도 그룹별 DLT가 자동으로 정해진다.
	@Bean
	DefaultErrorHandler kafkaErrorHandler(KafkaOperations<?, ?> kafkaOperations,
		@Value(INITIAL_INTERVAL) Duration initialInterval, @Value(MULTIPLIER) double multiplier,
		@Value(MAX_INTERVAL) Duration maxInterval, @Value(MAX_ELAPSED_TIME) Duration maxElapsedTime) {
		var deadLetter = new DeadLetterPublishingRecoverer(kafkaOperations, KafkaErrorHandlerConfig::deadLetterTopic);
		return errorHandler(deadLetter, retryBackOff(initialInterval, multiplier, maxInterval, maxElapsedTime));
	}

	// 실패 로그를 남기고 DLT로 보내는 오류 처리기를 만든다. 형식 오류와 업무상 처리 불가는 재시도하지 않는다.
	static DefaultErrorHandler errorHandler(ConsumerRecordRecoverer deadLetter, ExponentialBackOff backOff) {
		var errorHandler = new DefaultErrorHandler((record, exception) -> {
			logFailure(record, exception);
			deadLetter.accept(record, exception);
		}, backOff);
		errorHandler.addNotRetryableExceptions(InvalidEventException.class, UnprocessableEventException.class);
		return errorHandler;
	}

	// 지수 백오프를 만든다. 누적 대기가 maxElapsedTime을 넘으면 재시도를 멈춘다.
	static ExponentialBackOff retryBackOff(Duration initialInterval, double multiplier, Duration maxInterval,
		Duration maxElapsedTime) {
		var backOff = new ExponentialBackOff(initialInterval.toMillis(), multiplier);
		backOff.setMaxInterval(maxInterval.toMillis());
		backOff.setMaxElapsedTime(maxElapsedTime.toMillis());
		return backOff;
	}

	// DLT 토픽과 파티션을 정한다. 이름은 nirvana.dlt.{컨슈머 그룹}, 파티션은 원본과 같다. (K-16)
	static TopicPartition deadLetterTopic(ConsumerRecord<?, ?> record, Exception exception) {
		return new TopicPartition(DLT_PREFIX + consumerGroup(exception), record.partition());
	}

	private static String consumerGroup(Exception exception) {
		if (exception instanceof ListenerExecutionFailedException failed && failed.getGroupId() != null) {
			return failed.getGroupId();
		}
		return KafkaUtils.getConsumerGroupId();
	}

	// payload는 남기지 않는다. 형식 오류는 WARN, 그 밖은 ERROR. (K-15, K-18)
	private static void logFailure(ConsumerRecord<?, ?> record, Exception exception) {
		JsonNode envelope = readEnvelope(record);
		String eventId = envelope.path("eventId").asString(null);
		String eventType = envelope.path("eventType").asString(null);
		if (hasCause(exception, InvalidEventException.class)) {
			log.warn("형식 오류 이벤트를 DLT로 보낸다. eventId={} eventType={} topic={} partition={} offset={}",
				eventId, eventType, record.topic(), record.partition(), record.offset());
			return;
		}
		log.error("처리하지 못한 이벤트를 DLT로 보낸다. eventId={} eventType={} topic={} partition={} offset={}",
			eventId, eventType, record.topic(), record.partition(), record.offset(), exception);
	}

	// 로그용으로 봉투를 읽는다. 읽을 수 없으면 빈 객체다.
	private static JsonNode readEnvelope(ConsumerRecord<?, ?> record) {
		if (!(record.value() instanceof String value)) {
			return JSON.createObjectNode();
		}
		try {
			return JSON.readTree(value);
		} catch (RuntimeException exception) {
			return JSON.createObjectNode();
		}
	}

	private static boolean hasCause(Throwable exception, Class<? extends Throwable> type) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (type.isInstance(cause)) {
				return true;
			}
		}
		return false;
	}
}
