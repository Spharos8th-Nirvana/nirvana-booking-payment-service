package com.nirvana.bookingpayment.payment.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.kafka.core.KafkaTemplate;

class PaymentKafkaPublisherTest {

	@ParameterizedTest
	@CsvSource({
		"VirtualAccountIssued, nirvana.payment.virtual-account-issued, {}",
		"VirtualAccountDepositDueSoon, nirvana.payment.virtual-account-deposit-due-soon, {}",
		"RefundSucceeded, nirvana.payment.refund-succeeded, {}",
		"RefundFailed, nirvana.payment.refund-failed, {}",
		"RefundAccountRequested, nirvana.payment.refund-account-requested, {}",
		"PaymentSucceeded, nirvana.payment.payment-succeeded, {}",
		"PaymentSucceeded, nirvana.payment.payment-succeeded, {\"schemaVersion\":1}"
	})
	void publishesOnTheEventTopicWithTheBookingKey(String eventType, String topic, String payload) {
		@SuppressWarnings("unchecked")
		KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
		when(kafka.send(topic, "booking-uuid", payload)).thenReturn(CompletableFuture.completedFuture(null));

		assertThat(new PaymentKafkaPublisher(kafka).publish(eventType, "booking-uuid", payload)).isEmpty();
		verify(kafka).send(topic, "booking-uuid", payload);
	}
}
