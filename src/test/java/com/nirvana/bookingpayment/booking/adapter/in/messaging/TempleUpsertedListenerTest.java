package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.EVENT_ID;
import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.envelope;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.application.port.in.SyncTempleGateUseCase;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;

class TempleUpsertedListenerTest {

	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 12, 8, 3, 0, 0, 123_000_000);

	private final SyncTempleGateUseCase temples = mock(SyncTempleGateUseCase.class);
	private final TempleUpsertedListener listener = new TempleUpsertedListener(temples);

	@Test
	void 봉투의_payload와_발생_시각으로_게이트_갱신을_요청한다() {
		listener.onTempleEvent(record(TEMPLE_UUID, envelope("TempleUpserted", 1, payload())));

		verify(temples).sync(new SyncTempleGateUseCase.Command(EVENT_ID, TEMPLE_UUID, "봉은사",
			TempleGateStatus.ACTIVE, true, 40, 5L, OCCURRED_AT));
	}

	@Test
	void maxConcurrentCapacity가_없어도_받는다() {
		var payload = payload();
		payload.put("maxConcurrentCapacity", null);

		listener.onTempleEvent(record(TEMPLE_UUID, envelope("TempleUpserted", 1, payload)));

		verify(temples).sync(new SyncTempleGateUseCase.Command(EVENT_ID, TEMPLE_UUID, "봉은사",
			TempleGateStatus.ACTIVE, true, null, 5L, OCCURRED_AT));
	}

	@Test
	void TempleStatusChanged와_다른_eventType은_무시한다() {
		listener.onTempleEvent(record(TEMPLE_UUID, envelope("TempleStatusChanged", 1, Map.of())));

		verifyNoInteractions(temples);
	}

	@Test
	void 필수_필드가_없으면_형식_오류다() {
		var payload = payload();
		payload.remove("statusChanging");

		assertInvalid(record(TEMPLE_UUID, envelope("TempleUpserted", 1, payload)));
	}

	@Test
	void 모르는_status면_형식_오류다() {
		var payload = payload();
		payload.put("status", "DELETED");

		assertInvalid(record(TEMPLE_UUID, envelope("TempleUpserted", 1, payload)));
	}

	@Test
	void 레코드_키와_payload의_사찰이_다르면_형식_오류다() {
		assertInvalid(record(UUID.randomUUID(), envelope("TempleUpserted", 1, payload())));
	}

	@Test
	void 모르는_schemaVersion이면_형식_오류다() {
		assertInvalid(record(TEMPLE_UUID, envelope("TempleUpserted", 2, payload())));
	}

	private void assertInvalid(ConsumerRecord<String, String> record) {
		assertThatThrownBy(() -> listener.onTempleEvent(record)).isInstanceOf(InvalidEventException.class);
		verifyNoInteractions(temples);
	}

	private static ConsumerRecord<String, String> record(UUID key, String value) {
		return ListenerTestEnvelopes.record("nirvana.temple.temple-upserted", key.toString(), value);
	}

	private static Map<String, Object> payload() {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("templeUuid", TEMPLE_UUID);
		payload.put("ownerOperatorUuid", UUID.randomUUID());
		payload.put("name", "봉은사");
		payload.put("status", "ACTIVE");
		payload.put("statusChanging", true);
		payload.put("maxConcurrentCapacity", 40);
		payload.put("sourceVersion", 5);
		return payload;
	}
}
