package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.EVENT_ID;
import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.envelope;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.nirvana.bookingpayment.booking.application.port.in.SyncRefundPolicyUseCase;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;

class RefundPolicyListenerTest {

	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID POLICY_SET_UUID = UUID.randomUUID();
	private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 12, 8, 3, 0, 0, 123_000_000);
	private static final String EVENT_TYPE = "CancellationPolicyActivated";

	private final SyncRefundPolicyUseCase refundPolicies = mock(SyncRefundPolicyUseCase.class);
	private final RefundPolicyListener listener = new RefundPolicyListener(refundPolicies);

	@Test
	void 봉투의_payload와_발생_시각으로_사본_갱신을_요청한다() {
		listener.onRefundPolicyEvent(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload())));

		verify(refundPolicies).sync(new SyncRefundPolicyUseCase.Command(EVENT_ID, TEMPLE_UUID, POLICY_SET_UUID, 3,
			List.of(new RefundRule(7, 100), new RefundRule(0, 0)), OCCURRED_AT));
	}

	@Test
	void 다른_eventType은_무시한다() {
		listener.onRefundPolicyEvent(record(POLICY_SET_UUID, envelope("CancellationPolicyDeactivated", 1, Map.of())));

		verifyNoInteractions(refundPolicies);
	}

	@ParameterizedTest
	@ValueSource(strings = {"templeUuid", "policySetUuid", "versionNo", "rules"})
	void 필수_칸이_없으면_형식_오류다(String field) {
		var payload = payload();
		payload.remove(field);

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@Test
	void rules가_배열이_아니면_형식_오류다() {
		var payload = payload();
		payload.put("rules", Map.of("deadlineDaysBefore", 7, "refundRate", 100));

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@Test
	void rules가_비어_있으면_형식_오류다() {
		var payload = payload();
		payload.put("rules", List.of());

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@Test
	void 규정_구간에_칸이_없으면_형식_오류다() {
		var payload = payload();
		payload.put("rules", List.of(Map.of("deadlineDaysBefore", 7)));

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@Test
	void 규정_구간이_null이면_형식_오류다() {
		var payload = payload();
		var rules = new ArrayList<Object>();
		rules.add(null);
		payload.put("rules", rules);

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@ParameterizedTest
	@ValueSource(ints = {-1, 101})
	void 환불률이_0에서_100_밖이면_형식_오류다(int refundRate) {
		var payload = payload();
		payload.put("rules", List.of(rule(7, refundRate)));

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@Test
	void 남은_일수가_음수면_형식_오류다() {
		var payload = payload();
		payload.put("rules", List.of(rule(-1, 50)));

		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 1, payload)));
	}

	@Test
	void 레코드_키가_정책_묶음_UUID와_다르면_형식_오류다() {
		assertInvalid(record(TEMPLE_UUID, envelope(EVENT_TYPE, 1, payload())));
	}

	@Test
	void 모르는_schemaVersion이면_형식_오류다() {
		assertInvalid(record(POLICY_SET_UUID, envelope(EVENT_TYPE, 2, payload())));
	}

	private void assertInvalid(ConsumerRecord<String, String> record) {
		assertThatThrownBy(() -> listener.onRefundPolicyEvent(record)).isInstanceOf(InvalidEventException.class);
		verifyNoInteractions(refundPolicies);
	}

	private static ConsumerRecord<String, String> record(UUID key, String value) {
		return ListenerTestEnvelopes.record("nirvana.temple.cancellation-policy-activated", key.toString(), value);
	}

	private static Map<String, Object> payload() {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("templeUuid", TEMPLE_UUID);
		payload.put("policySetUuid", POLICY_SET_UUID);
		payload.put("versionNo", 3);
		payload.put("rules", List.of(rule(7, 100), rule(0, 0)));
		return payload;
	}

	private static Map<String, Object> rule(int deadlineDaysBefore, int refundRate) {
		return Map.of("deadlineDaysBefore", deadlineDaysBefore, "refundRate", refundRate);
	}
}
