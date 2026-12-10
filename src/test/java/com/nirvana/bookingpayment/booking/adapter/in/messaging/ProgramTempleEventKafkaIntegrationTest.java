package com.nirvana.bookingpayment.booking.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.annotation.DirtiesContext;

import com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders;

import tools.jackson.databind.json.JsonMapper;

// 실제 리스너·서비스·H2로 회차·프로그램·사찰·환불 규정 이벤트의 반영, 중복·순서 역전 무시, 형식 오류 DLT를 확인한다. (BK-48, K-14~17)
@SpringBootTest(properties = {
	InternalAuthTestHeaders.SECRET_PROPERTY,
	"spring.datasource.url=jdbc:h2:mem:program-temple-events;MODE=MySQL",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"app.datasource.payment.enabled=true",
	"app.datasource.payment.url=jdbc:h2:mem:program-temple-events-payment;MODE=MySQL;INIT=RUNSCRIPT FROM 'classpath:schema.sql'",
	"app.datasource.payment.username=sa",
	"app.datasource.payment.password=",
	"spring.jpa.hibernate.ddl-auto=create-drop",
	"booking-payment.events.retry.initial-interval=PT0.1S",
	"booking-payment.events.retry.max-interval=PT0.2S",
	"booking-payment.events.retry.max-elapsed-time=PT0.5S"
})
@EmbeddedKafka(partitions = 3, topics = {
	ProgramTempleEventKafkaIntegrationTest.SCHEDULE_LIFECYCLE, ProgramTempleEventKafkaIntegrationTest.PROGRAM_UPSERTED,
	ProgramTempleEventKafkaIntegrationTest.TEMPLE_UPSERTED, ProgramTempleEventKafkaIntegrationTest.SCHEDULE_DLT,
	ProgramTempleEventKafkaIntegrationTest.PROGRAM_DLT, ProgramTempleEventKafkaIntegrationTest.TEMPLE_DLT,
	ProgramTempleEventKafkaIntegrationTest.REFUND_POLICY, ProgramTempleEventKafkaIntegrationTest.REFUND_POLICY_DLT,
	"nirvana.payment.payment-succeeded", "nirvana.booking.booking-lifecycle"})
@DirtiesContext
class ProgramTempleEventKafkaIntegrationTest {

	static final String SCHEDULE_LIFECYCLE = "nirvana.program.schedule-lifecycle";
	static final String PROGRAM_UPSERTED = "nirvana.program.program-upserted";
	static final String TEMPLE_UPSERTED = "nirvana.temple.temple-upserted";
	static final String SCHEDULE_DLT = "nirvana.dlt.booking-schedule-inventory";
	static final String PROGRAM_DLT = "nirvana.dlt.booking-program-reference";
	static final String TEMPLE_DLT = "nirvana.dlt.booking-temple-gate";
	static final String REFUND_POLICY = "nirvana.temple.cancellation-policy-activated";
	static final String REFUND_POLICY_DLT = "nirvana.dlt.booking-refund-policy";
	private static final int PARTITION = 1;
	private static final Duration WAIT = Duration.ofSeconds(20);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	private KafkaTemplate<String, String> kafka;
	@Autowired
	private EmbeddedKafkaBroker broker;
	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void 회차_생성으로_재고를_만들고_정원은_늘_때만_반영하며_판매_상태_변경은_무시한다() throws Exception {
		var scheduleUuid = UUID.randomUUID();
		send(SCHEDULE_LIFECYCLE, scheduleUuid, envelope(UUID.randomUUID(), "ScheduleCreated", created(scheduleUuid, 10)));
		await().atMost(WAIT).until(() -> capacity(scheduleUuid) != null);
		assertThat(jdbc.queryForObject("SELECT endDate FROM scheduleInventory WHERE scheduleUuid = ?",
			LocalDate.class, scheduleUuid.toString())).isEqualTo(LocalDate.of(2027, 1, 6));

		send(SCHEDULE_LIFECYCLE, scheduleUuid, envelope(UUID.randomUUID(), "ScheduleCreated", created(scheduleUuid, 99)));
		send(SCHEDULE_LIFECYCLE, scheduleUuid, envelope(UUID.randomUUID(), "ScheduleSaleStatusChanged",
			Map.of("scheduleUuid", scheduleUuid, "bookable", false, "saleVersion", 2)));
		send(SCHEDULE_LIFECYCLE, scheduleUuid, capacityChanged(UUID.randomUUID(), scheduleUuid, 8));
		send(SCHEDULE_LIFECYCLE, scheduleUuid, capacityChanged(UUID.randomUUID(), scheduleUuid, 15));

		await().atMost(WAIT).until(() -> Integer.valueOf(15).equals(capacity(scheduleUuid)));
		assertThat(jdbc.queryForObject("SELECT bookable FROM scheduleInventory WHERE scheduleUuid = ?",
			Boolean.class, scheduleUuid.toString())).isTrue();
	}

	@Test
	void 생성_전에_온_정원_변경은_재시도한_뒤_DLT로_간다() throws Exception {
		var scheduleUuid = UUID.randomUUID();
		var eventId = UUID.randomUUID();
		send(SCHEDULE_LIFECYCLE, scheduleUuid, capacityChanged(eventId, scheduleUuid, 15));

		awaitDeadLetter(SCHEDULE_DLT, scheduleUuid.toString());
		assertThat(processedCount(eventId)).isZero();
	}

	@Test
	void 키와_payload의_회차가_다르면_재시도_없이_DLT로_간다() throws Exception {
		var key = UUID.randomUUID();
		send(SCHEDULE_LIFECYCLE, key, envelope(UUID.randomUUID(), "ScheduleCreated", created(UUID.randomUUID(), 10)));

		awaitDeadLetter(SCHEDULE_DLT, key.toString());
	}

	@Test
	void 프로그램_사본은_같은_eventId를_한_번만_처리하고_낮은_sourceVersion을_무시한다() throws Exception {
		var programUuid = UUID.randomUUID();
		var eventId = UUID.randomUUID();
		send(PROGRAM_UPSERTED, programUuid, envelope(eventId, "ProgramUpserted", program(programUuid, "첫 이름", 2)));
		await().atMost(WAIT).until(() -> programName(programUuid) != null);

		send(PROGRAM_UPSERTED, programUuid, envelope(eventId, "ProgramUpserted", program(programUuid, "중복", 9)));
		send(PROGRAM_UPSERTED, programUuid,
			envelope(UUID.randomUUID(), "ProgramUpserted", program(programUuid, "옛 이름", 1)));
		send(PROGRAM_UPSERTED, programUuid,
			envelope(UUID.randomUUID(), "ProgramUpserted", program(programUuid, "새 이름", 3)));

		await().atMost(WAIT).until(() -> "새 이름".equals(programName(programUuid)));
		assertThat(processedCount(eventId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT sourceVersion FROM programReferences WHERE programUuid = ?",
			Long.class, programUuid.toString())).isEqualTo(3L);
	}

	@Test
	void 프로그램_payload_필수_필드가_없으면_DLT로_간다() throws Exception {
		var programUuid = UUID.randomUUID();
		var payload = program(programUuid, "이름", 1);
		payload.remove("adultPrice");
		send(PROGRAM_UPSERTED, programUuid, envelope(UUID.randomUUID(), "ProgramUpserted", payload));

		awaitDeadLetter(PROGRAM_DLT, programUuid.toString());
		assertThat(programName(programUuid)).isNull();
	}

	@Test
	void 사찰_게이트는_sourceVersion이_클_때만_갱신하고_TempleStatusChanged는_무시한다() throws Exception {
		var templeUuid = UUID.randomUUID();
		send(TEMPLE_UPSERTED, templeUuid, envelope(UUID.randomUUID(), "TempleUpserted", temple(templeUuid, "ACTIVE", 5)));
		await().atMost(WAIT).until(() -> templeStatus(templeUuid) != null);

		send(TEMPLE_UPSERTED, templeUuid, envelope(UUID.randomUUID(), "TempleUpserted", temple(templeUuid, "CLOSED", 4)));
		send(TEMPLE_UPSERTED, templeUuid,
			envelope(UUID.randomUUID(), "TempleStatusChanged", temple(templeUuid, "CLOSED", 9)));
		send(TEMPLE_UPSERTED, templeUuid,
			envelope(UUID.randomUUID(), "TempleUpserted", temple(templeUuid, "INACTIVE", 6)));

		await().atMost(WAIT).until(() -> "INACTIVE".equals(templeStatus(templeUuid)));
	}

	@Test
	void 사찰_봉투가_JSON이_아니면_DLT로_간다() throws Exception {
		var templeUuid = UUID.randomUUID();
		kafka.send(new ProducerRecord<>(TEMPLE_UPSERTED, PARTITION, templeUuid.toString(), "{not json"))
			.get(5, TimeUnit.SECONDS);

		var dead = awaitDeadLetter(TEMPLE_DLT, templeUuid.toString());
		assertThat(dead.partition()).isEqualTo(PARTITION);
	}

	@Test
	void 환불_규정_사본은_versionNo가_클_때만_갱신하고_같은_eventId는_한_번만_처리한다() throws Exception {
		var templeUuid = UUID.randomUUID();
		var firstSet = UUID.randomUUID();
		var eventId = UUID.randomUUID();
		send(REFUND_POLICY, firstSet, envelope(eventId, "CancellationPolicyActivated", policy(templeUuid, firstSet, 2)));
		await().atMost(WAIT).until(() -> policyVersion(templeUuid) != null);

		var oldSet = UUID.randomUUID();
		var newSet = UUID.randomUUID();
		send(REFUND_POLICY, firstSet, envelope(eventId, "CancellationPolicyActivated", policy(templeUuid, firstSet, 9)));
		send(REFUND_POLICY, oldSet, envelope(UUID.randomUUID(), "CancellationPolicyActivated",
			policy(templeUuid, oldSet, 1)));
		send(REFUND_POLICY, newSet, envelope(UUID.randomUUID(), "CancellationPolicyActivated",
			policy(templeUuid, newSet, 3)));

		await().atMost(WAIT).until(() -> Integer.valueOf(3).equals(policyVersion(templeUuid)));
		assertThat(processedCount(eventId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT policySetUuid FROM policyReferences WHERE templeUuid = ?",
			String.class, templeUuid.toString())).isEqualTo(newSet.toString());
	}

	@Test
	void 환불_규정_키가_정책_묶음과_다르면_DLT로_간다() throws Exception {
		var templeUuid = UUID.randomUUID();
		send(REFUND_POLICY, templeUuid, envelope(UUID.randomUUID(), "CancellationPolicyActivated",
			policy(templeUuid, UUID.randomUUID(), 1)));

		awaitDeadLetter(REFUND_POLICY_DLT, templeUuid.toString());
		assertThat(policyVersion(templeUuid)).isNull();
	}

	private void send(String topic, UUID key, String value) throws Exception {
		kafka.send(new ProducerRecord<>(topic, PARTITION, key.toString(), value)).get(5, TimeUnit.SECONDS);
	}

	private ConsumerRecord<String, String> awaitDeadLetter(String topic, String key) {
		var props = KafkaTestUtils.consumerProps(broker, "dlt-check-" + UUID.randomUUID(), false);
		var factory = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer());
		try (var consumer = factory.createConsumer()) {
			broker.consumeFromAnEmbeddedTopic(consumer, topic);
			var deadline = System.nanoTime() + WAIT.toNanos();
			while (System.nanoTime() < deadline) {
				for (var record : KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(1))) {
					if (key.equals(record.key())) {
						return record;
					}
				}
			}
		}
		throw new AssertionError("DLT " + topic + "에 key=" + key + " 메시지가 없다");
	}

	private Integer capacity(UUID scheduleUuid) {
		return jdbc.query("SELECT capacity FROM scheduleInventory WHERE scheduleUuid = ?",
			rs -> rs.next() ? rs.getInt(1) : null, scheduleUuid.toString());
	}

	private String programName(UUID programUuid) {
		return jdbc.query("SELECT name FROM programReferences WHERE programUuid = ?",
			rs -> rs.next() ? rs.getString(1) : null, programUuid.toString());
	}

	private Integer policyVersion(UUID templeUuid) {
		return jdbc.query("SELECT versionNo FROM policyReferences WHERE templeUuid = ?",
			rs -> rs.next() ? rs.getInt(1) : null, templeUuid.toString());
	}

	private String templeStatus(UUID templeUuid) {
		return jdbc.query("SELECT status FROM templeGates WHERE templeUuid = ?",
			rs -> rs.next() ? rs.getString(1) : null, templeUuid.toString());
	}

	private int processedCount(UUID eventId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM processedEvents WHERE eventId = ?", Integer.class,
			eventId.toString());
	}

	private static Map<String, Object> created(UUID scheduleUuid, int capacity) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("scheduleUuid", scheduleUuid);
		payload.put("programUuid", UUID.randomUUID());
		payload.put("templeUuid", UUID.randomUUID());
		payload.put("startDate", "2027-01-05");
		payload.put("capacity", capacity);
		payload.put("bookable", true);
		payload.put("saleVersion", 1);
		payload.put("endDate", "2027-01-06");
		return payload;
	}

	private static String capacityChanged(UUID eventId, UUID scheduleUuid, int capacity) {
		return envelope(eventId, "ScheduleCapacityChanged", Map.of("scheduleUuid", scheduleUuid, "capacity", capacity));
	}

	private static Map<String, Object> program(UUID programUuid, String name, long sourceVersion) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("programUuid", programUuid);
		payload.put("templeUuid", UUID.randomUUID());
		payload.put("templeName", "봉은사");
		payload.put("name", name);
		payload.put("category", "TEMPLE_FOOD");
		payload.put("adultPrice", 30_000);
		payload.put("youthPrice", 20_000);
		payload.put("status", "ACTIVE");
		payload.put("adminSuspended", false);
		payload.put("sourceVersion", sourceVersion);
		return payload;
	}

	private static Map<String, Object> temple(UUID templeUuid, String status, long sourceVersion) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("templeUuid", templeUuid);
		payload.put("ownerOperatorUuid", UUID.randomUUID());
		payload.put("name", "봉은사");
		payload.put("status", status);
		payload.put("statusChanging", false);
		payload.put("maxConcurrentCapacity", 40);
		payload.put("sourceVersion", sourceVersion);
		return payload;
	}

	private static Map<String, Object> policy(UUID templeUuid, UUID policySetUuid, int versionNo) {
		var payload = new LinkedHashMap<String, Object>();
		payload.put("templeUuid", templeUuid);
		payload.put("policySetUuid", policySetUuid);
		payload.put("versionNo", versionNo);
		payload.put("rules", List.of(Map.of("deadlineDaysBefore", 7, "refundRate", 100),
			Map.of("deadlineDaysBefore", 1, "refundRate", 50)));
		return payload;
	}

	private static String envelope(UUID eventId, String eventType, Map<String, Object> payload) {
		var envelope = new LinkedHashMap<String, Object>();
		envelope.put("eventId", eventId);
		envelope.put("eventType", eventType);
		envelope.put("schemaVersion", 1);
		envelope.put("occurredAt", "2026-12-08T03:00:00Z");
		envelope.put("producer", "program-temple-service");
		envelope.put("traceparent", null);
		envelope.put("payload", payload);
		return JSON.writeValueAsString(envelope);
	}
}
