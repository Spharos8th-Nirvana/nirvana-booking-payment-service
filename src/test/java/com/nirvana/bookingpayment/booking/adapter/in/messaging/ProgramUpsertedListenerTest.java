package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.EVENT_ID;
import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.envelope;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import com.nirvana.bookingpayment.booking.application.port.in.SyncProgramReferenceUseCase;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;

class ProgramUpsertedListenerTest {

	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();

	private final SyncProgramReferenceUseCase programs = mock(SyncProgramReferenceUseCase.class);
	private final ProgramUpsertedListener listener = new ProgramUpsertedListener(programs);

	@Test
	void 봉투의_payload와_발생_시각으로_사본_갱신을_요청한다() {
		listener.onProgramEvent(record(PROGRAM_UUID, envelope("ProgramUpserted", 1, payload())));

		verify(programs).sync(new SyncProgramReferenceUseCase.Command(EVENT_ID, PROGRAM_UUID, TEMPLE_UUID, "봉은사",
			"산사의 하루", ProgramReferenceCategory.TEMPLE_STAY, 80_000, 50_000, ProgramReferenceStatus.SUSPENDED, false,
			7L, LocalDateTime.of(2026, 12, 8, 3, 0, 0, 123_000_000)));
	}

	@ParameterizedTest
	@EnumSource(ProgramReferenceCategory.class)
	void 새_category_5개를_그대로_저장한다(ProgramReferenceCategory category) {
		var payload = payload();
		payload.put("category", category.name());

		listener.onProgramEvent(record(PROGRAM_UUID, envelope("ProgramUpserted", 1, payload)));

		verify(programs).sync(argThat(command -> command.category() == category));
	}

	@ParameterizedTest
	@CsvSource({"OVERNIGHT, TEMPLE_STAY", "DAY, TEMPLE_STAY", "REST, MINDFULNESS", "EXPERIENCE, OTHER"})
	void 전환_기간에는_옛_category를_새_값으로_바꿔_저장한다(String legacy, ProgramReferenceCategory expected) {
		var payload = payload();
		payload.put("category", legacy);

		listener.onProgramEvent(record(PROGRAM_UUID, envelope("ProgramUpserted", 1, payload)));

		verify(programs).sync(argThat(command -> command.category() == expected));
	}

	@Test
	void 다른_eventType은_무시한다() {
		listener.onProgramEvent(record(PROGRAM_UUID, envelope("ProgramAdminSuspended", 1, Map.of())));

		verifyNoInteractions(programs);
	}

	@Test
	void 필수_필드가_없으면_형식_오류다() {
		var payload = payload();
		payload.remove("sourceVersion");

		assertInvalid(record(PROGRAM_UUID, envelope("ProgramUpserted", 1, payload)));
	}

	@Test
	void 모르는_category면_형식_오류다() {
		var payload = payload();
		payload.put("category", "CAMP");

		assertInvalid(record(PROGRAM_UUID, envelope("ProgramUpserted", 1, payload)));
	}

	@Test
	void 가격이_음수면_형식_오류다() {
		var payload = payload();
		payload.put("youthPrice", -1);

		assertInvalid(record(PROGRAM_UUID, envelope("ProgramUpserted", 1, payload)));
	}

	@Test
	void 레코드_키와_payload의_프로그램이_다르면_형식_오류다() {
		assertInvalid(record(UUID.randomUUID(), envelope("ProgramUpserted", 1, payload())));
	}

	@Test
	void 모르는_schemaVersion이면_형식_오류다() {
		assertInvalid(record(PROGRAM_UUID, envelope("ProgramUpserted", 2, payload())));
	}

	private void assertInvalid(ConsumerRecord<String, String> record) {
		assertThatThrownBy(() -> listener.onProgramEvent(record)).isInstanceOf(InvalidEventException.class);
		verifyNoInteractions(programs);
	}

	private static ConsumerRecord<String, String> record(UUID key, String value) {
		return ListenerTestEnvelopes.record("nirvana.program.program-upserted", key.toString(), value);
	}

	private static Map<String, Object> payload() {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("programUuid", PROGRAM_UUID);
		payload.put("templeUuid", TEMPLE_UUID);
		payload.put("templeName", "봉은사");
		payload.put("name", "산사의 하루");
		payload.put("category", "TEMPLE_STAY");
		payload.put("adultPrice", 80_000);
		payload.put("youthPrice", 50_000);
		payload.put("status", "SUSPENDED");
		payload.put("adminSuspended", false);
		payload.put("sourceVersion", 7);
		return payload;
	}
}
