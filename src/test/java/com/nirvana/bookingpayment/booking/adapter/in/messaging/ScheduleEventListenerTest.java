package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.EVENT_ID;
import static com.nirvana.bookingpayment.booking.adapter.in.messaging.ListenerTestEnvelopes.envelope;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.ChangeCapacityCommand;
import com.nirvana.bookingpayment.booking.application.port.in.SyncScheduleInventoryUseCase.CreateCommand;
import com.nirvana.bookingpayment.global.kafka.InvalidEventException;

class ScheduleEventListenerTest {

	private static final UUID SCHEDULE_UUID = UUID.randomUUID();
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();

	private final SyncScheduleInventoryUseCase schedules = mock(SyncScheduleInventoryUseCase.class);
	private final ScheduleEventListener listener = new ScheduleEventListener(schedules);

	@Test
	void 회차_생성_봉투로_재고_생성을_요청하고_endsAt은_UTC_초_단위로_넘긴다() {
		listener.onScheduleEvent(record(SCHEDULE_UUID, envelope("ScheduleCreated", 1, created())));

		var command = ArgumentCaptor.forClass(CreateCommand.class);
		verify(schedules).create(command.capture());
		assertThat(command.getValue()).isEqualTo(new CreateCommand(EVENT_ID, SCHEDULE_UUID, PROGRAM_UUID, TEMPLE_UUID,
			LocalDate.of(2027, 1, 5), LocalDateTime.of(2027, 1, 6, 3, 0, 59), 20));
	}

	@Test
	void endsAt이_없으면_null로_넘긴다() {
		var payload = created();
		payload.put("endsAt", null);

		listener.onScheduleEvent(record(SCHEDULE_UUID, envelope("ScheduleCreated", 1, payload)));

		var command = ArgumentCaptor.forClass(CreateCommand.class);
		verify(schedules).create(command.capture());
		assertThat(command.getValue().endsAt()).isNull();
	}

	@Test
	void 정원_변경_봉투로_정원_반영을_요청한다() {
		listener.onScheduleEvent(record(SCHEDULE_UUID,
			envelope("ScheduleCapacityChanged", 1, Map.of("scheduleUuid", SCHEDULE_UUID, "capacity", 30))));

		verify(schedules).changeCapacity(new ChangeCapacityCommand(EVENT_ID, SCHEDULE_UUID, 30));
	}

	@Test
	void 판매_상태_변경과_모르는_eventType은_무시한다() {
		listener.onScheduleEvent(record(SCHEDULE_UUID, envelope("ScheduleSaleStatusChanged", 1,
			Map.of("scheduleUuid", SCHEDULE_UUID, "bookable", false, "saleVersion", 2))));
		listener.onScheduleEvent(record(SCHEDULE_UUID, envelope("ScheduleCanceled", 9, Map.of())));

		verifyNoInteractions(schedules);
	}

	@Test
	void JSON이_아니면_형식_오류다() {
		assertInvalid(record(SCHEDULE_UUID, "{not json"));
	}

	@Test
	void 필수_필드가_없으면_형식_오류다() {
		var payload = created();
		payload.remove("startDate");

		assertInvalid(record(SCHEDULE_UUID, envelope("ScheduleCreated", 1, payload)));
	}

	@Test
	void 정원이_1보다_작으면_형식_오류다() {
		assertInvalid(record(SCHEDULE_UUID,
			envelope("ScheduleCapacityChanged", 1, Map.of("scheduleUuid", SCHEDULE_UUID, "capacity", 0))));
	}

	@Test
	void 레코드_키와_payload의_회차가_다르면_형식_오류다() {
		assertInvalid(record(UUID.randomUUID(), envelope("ScheduleCreated", 1, created())));
	}

	@Test
	void 모르는_schemaVersion이면_형식_오류다() {
		assertInvalid(record(SCHEDULE_UUID, envelope("ScheduleCreated", 2, created())));
	}

	private void assertInvalid(ConsumerRecord<String, String> record) {
		assertThatThrownBy(() -> listener.onScheduleEvent(record)).isInstanceOf(InvalidEventException.class);
		verifyNoInteractions(schedules);
	}

	private static ConsumerRecord<String, String> record(UUID key, String value) {
		return ListenerTestEnvelopes.record("nirvana.program.schedule-lifecycle", key.toString(), value);
	}

	private static Map<String, Object> created() {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("scheduleUuid", SCHEDULE_UUID);
		payload.put("programUuid", PROGRAM_UUID);
		payload.put("templeUuid", TEMPLE_UUID);
		payload.put("startDate", "2027-01-05");
		payload.put("capacity", 20);
		payload.put("bookable", true);
		payload.put("saleVersion", 1);
		payload.put("endsAt", "2027-01-06T03:00:59.900Z");
		return payload;
	}
}
