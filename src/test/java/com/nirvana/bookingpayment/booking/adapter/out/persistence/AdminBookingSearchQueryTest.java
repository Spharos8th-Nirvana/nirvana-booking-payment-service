package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSummary;
import com.nirvana.bookingpayment.booking.application.service.BookingQueryService;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

import tools.jackson.databind.json.JsonMapper;

// 관리자 전체 예약 검색의 조건·조합·부분 일치·페이지·정렬과 사본 채우기를 H2로 확인한다. (BK-31)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingPersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class,
	SaleReferencePersistenceAdapter.class, TempleGateMapper.class, ProgramReferenceMapper.class,
	PolicyReferenceMapper.class, ScheduleInventoryPersistenceAdapter.class, ScheduleInventoryMapper.class})
class AdminBookingSearchQueryTest {

	private static final AdminBookingSearchCondition NO_CONDITION = new AdminBookingSearchCondition(null, null, null,
		null);
	private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);
	private static final LocalDateTime PLACED_AT = LocalDateTime.of(2027, 1, 5, 1, 0);
	private static final LocalDate START_DATE = LocalDate.of(2027, 2, 4);

	@Autowired
	private BookingPersistenceAdapter bookingAdapter;

	@Autowired
	private SaleReferencePersistenceAdapter saleReferenceAdapter;

	@Autowired
	private ScheduleInventoryPersistenceAdapter scheduleInventoryAdapter;

	@Autowired
	private TestEntityManager entityManager;

	private BookingQueryService service;
	private UUID bongeunsa;
	private UUID jogyesa;
	private UUID schedule;

	@BeforeEach
	void setUp() {
		service = new BookingQueryService(bookingAdapter, scheduleInventoryAdapter, saleReferenceAdapter,
			JsonMapper.builder().build(), Clock.systemUTC());
		bongeunsa = saveTempleGate("봉은사");
		jogyesa = saveTempleGate("조계사");
		schedule = saveSchedule(START_DATE);
	}

	@Test
	void 조건이_없으면_전체_예약을_최신_신청순으로_사찰명과_체험_날짜를_채워_준다() {
		Booking first = save("BK20270105AAAA2222", bongeunsa, "홍길동");
		Booking second = save("BK20270105BBBB3333", jogyesa, "김철수");
		flushAndClear();

		Page<AdminBookingSummary> page = service.listBookings(NO_CONDITION, FIRST_PAGE);

		assertThat(page.getContent())
			.extracting(AdminBookingSummary::bookingUuid, AdminBookingSummary::bookingNumber,
				AdminBookingSummary::templeName, AdminBookingSummary::contactName,
				AdminBookingSummary::programTitle, AdminBookingSummary::startDate, AdminBookingSummary::status)
			.containsExactly(
				tuple(second.getUuid(), "BK20270105BBBB3333", "조계사", "김철수", "템플스테이", START_DATE,
					BookingStatus.PENDING_PAYMENT),
				tuple(first.getUuid(), "BK20270105AAAA2222", "봉은사", "홍길동", "템플스테이", START_DATE,
					BookingStatus.PENDING_PAYMENT));
	}

	@Test
	void 신청_시각이_늦은_예약이_id와_관계없이_먼저다() {
		Booking older = save("BK20270105AAAA2222", bongeunsa, "홍길동");
		Booking newer = save("BK20270105BBBB3333", bongeunsa, "김철수");
		flushAndClear();
		changeCreatedAt(older, LocalDateTime.of(2027, 1, 6, 0, 0));
		changeCreatedAt(newer, LocalDateTime.of(2027, 1, 5, 0, 0));

		assertThat(service.listBookings(NO_CONDITION, FIRST_PAGE).getContent())
			.extracting(AdminBookingSummary::bookingUuid)
			.containsExactly(older.getUuid(), newer.getUuid());
	}

	@Test
	void 상태를_주면_그_상태만_준다() {
		save("BK20270105AAAA2222", bongeunsa, "홍길동");
		Booking confirmed = saveConfirmed("BK20270105BBBB3333", bongeunsa, "김철수");
		flushAndClear();

		assertThat(search(new AdminBookingSearchCondition(null, null, null, BookingStatus.CONFIRMED)))
			.containsExactly(confirmed.getUuid());
		assertThat(search(new AdminBookingSearchCondition(null, null, null, BookingStatus.NOSHOW))).isEmpty();
	}

	@Test
	void 예약번호_예약자_이름_사찰명은_부분_일치로_거른다() {
		Booking hong = save("BK20270105AAAA2222", bongeunsa, "홍길동");
		Booking kim = save("BK20270105BBBB3333", jogyesa, "김철수");
		flushAndClear();

		assertThat(search(new AdminBookingSearchCondition("AAA", null, null, null)))
			.containsExactly(hong.getUuid());
		assertThat(search(new AdminBookingSearchCondition(null, null, "철", null)))
			.containsExactly(kim.getUuid());
		assertThat(search(new AdminBookingSearchCondition(null, "은사", null, null)))
			.containsExactly(hong.getUuid());
		assertThat(search(new AdminBookingSearchCondition(null, "사", null, null)))
			.containsExactly(kim.getUuid(), hong.getUuid());
		assertThat(search(new AdminBookingSearchCondition(null, "해인사", null, null))).isEmpty();
	}

	@Test
	void 조건을_함께_주면_모두_맞는_예약만_준다() {
		save("BK20270105AAAA2222", bongeunsa, "홍길동");
		Booking target = saveConfirmed("BK20270105AAAA3333", bongeunsa, "홍길순");
		saveConfirmed("BK20270105AAAA4444", jogyesa, "홍길순");
		flushAndClear();

		assertThat(search(new AdminBookingSearchCondition("AAAA", "봉은", "홍길", BookingStatus.CONFIRMED)))
			.containsExactly(target.getUuid());
	}

	@Test
	void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() {
		Booking underscore = save("BK20270105AAAA2222", bongeunsa, "홍_동");
		save("BK20270105BBBB3333", bongeunsa, "홍길동");
		flushAndClear();

		assertThat(search(new AdminBookingSearchCondition(null, null, "_", null)))
			.containsExactly(underscore.getUuid());
		assertThat(search(new AdminBookingSearchCondition(null, null, "%", null))).isEmpty();
	}

	@Test
	void 페이지를_나눠도_개수는_같은_조건으로_센다() {
		Booking first = save("BK20270105AAAA2222", bongeunsa, "홍길동");
		Booking second = save("BK20270105AAAA3333", bongeunsa, "홍길동");
		Booking third = save("BK20270105AAAA4444", bongeunsa, "홍길동");
		save("BK20270105BBBB5555", jogyesa, "김철수");
		flushAndClear();
		AdminBookingSearchCondition hong = new AdminBookingSearchCondition(null, null, "홍", null);

		Page<AdminBookingSummary> firstPage = service.listBookings(hong, PageRequest.of(0, 2));
		Page<AdminBookingSummary> secondPage = service.listBookings(hong, PageRequest.of(1, 2));

		assertThat(firstPage.getContent()).extracting(AdminBookingSummary::bookingUuid)
			.containsExactly(third.getUuid(), second.getUuid());
		assertThat(secondPage.getContent()).extracting(AdminBookingSummary::bookingUuid)
			.containsExactly(first.getUuid());
		assertThat(firstPage.getTotalElements()).isEqualTo(3);
		assertThat(firstPage.getTotalPages()).isEqualTo(2);
	}

	@Test
	void 사찰_사본과_회차_재고가_없으면_사찰명과_체험_날짜는_null이고_사찰명_검색에는_걸리지_않는다() {
		Booking orphan = save("BK20270105AAAA2222", UUID.randomUUID(), UUID.randomUUID(), "홍길동");
		flushAndClear();

		assertThat(service.listBookings(NO_CONDITION, FIRST_PAGE).getContent()).singleElement()
			.satisfies(summary -> {
				assertThat(summary.bookingUuid()).isEqualTo(orphan.getUuid());
				assertThat(summary.templeName()).isNull();
				assertThat(summary.startDate()).isNull();
			});
		assertThat(search(new AdminBookingSearchCondition(null, "사", null, null))).isEmpty();
	}

	private List<UUID> search(AdminBookingSearchCondition condition) {
		return service.listBookings(condition, FIRST_PAGE).getContent().stream()
			.map(AdminBookingSummary::bookingUuid)
			.toList();
	}

	private Booking save(String bookingNumber, UUID templeUuid, String contactName) {
		return save(bookingNumber, templeUuid, schedule, contactName);
	}

	private Booking saveConfirmed(String bookingNumber, UUID templeUuid, String contactName) {
		Booking booking = save(bookingNumber, templeUuid, contactName);
		booking.confirm(UUID.randomUUID(), PLACED_AT.plusMinutes(30));
		return bookingAdapter.save(booking);
	}

	private Booking save(String bookingNumber, UUID templeUuid, UUID scheduleUuid, String contactName) {
		return bookingAdapter.save(Booking.placeBuilder()
			.bookingNumber(bookingNumber)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(templeUuid)
			.programTitle("템플스테이")
			.adultCount(1)
			.youthCount(0)
			.totalPrice(80_000)
			.contactName(contactName)
			.contactPhone("01012345678")
			.contactCountryCode("KR")
			.idempotencyKey(bookingNumber)
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot(ReferenceFixtures.RULES)
			.placedAt(PLACED_AT)
			.build());
	}

	private UUID saveTempleGate(String templeName) {
		UUID templeUuid = UUID.randomUUID();
		entityManager.persist(TempleGateJpaEntity.builder()
			.templeUuid(templeUuid)
			.templeName(templeName)
			.status(TempleGateStatus.ACTIVE)
			.sourceVersion(1L)
			.updatedAt(ReferenceFixtures.UPDATED_AT)
			.build());
		return templeUuid;
	}

	private UUID saveSchedule(LocalDate startDate) {
		UUID scheduleUuid = UUID.randomUUID();
		entityManager.persist(ScheduleInventoryJpaEntity.builder()
			.scheduleUuid(scheduleUuid)
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(startDate)
			.capacity(20)
			.saleVersion(1)
			.bookable(true)
			.build());
		return scheduleUuid;
	}

	private void changeCreatedAt(Booking booking, LocalDateTime createdAt) {
		entityManager.getEntityManager()
			.createNativeQuery("update bookings set createdAt = ?1 where uuid = ?2")
			.setParameter(1, createdAt)
			.setParameter(2, booking.getUuid().toString())
			.executeUpdate();
	}

	private void flushAndClear() {
		entityManager.flush();
		entityManager.clear();
	}
}
