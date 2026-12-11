package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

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

import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 운영자 사찰 예약 검색의 사찰 한정·조건·체험 날짜 범위·정렬과 취소 이력 묶음 읽기를 H2로 확인한다. (BK-21, BK-23)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingPersistenceAdapter.class, BookingMapper.class,
	BookingParticipantMapper.class, BookingTermsAgreementMapper.class, BookingStatusHistoryMapper.class})
class OperatorBookingSearchQueryTest {

	private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);
	private static final LocalDateTime PLACED_AT = LocalDateTime.of(2027, 1, 5, 1, 0);
	private static final LocalDate FEB_4 = LocalDate.of(2027, 2, 4);
	private static final LocalDate FEB_11 = LocalDate.of(2027, 2, 11);

	@Autowired
	private BookingPersistenceAdapter bookingAdapter;

	@Autowired
	private TestEntityManager entityManager;

	private UUID temple;
	private UUID otherTemple;
	private UUID feb4Schedule;
	private UUID feb11Schedule;

	@BeforeEach
	void setUp() {
		temple = UUID.randomUUID();
		otherTemple = UUID.randomUUID();
		feb4Schedule = saveSchedule(FEB_4);
		feb11Schedule = saveSchedule(FEB_11);
	}

	@Test
	void 요청한_사찰의_예약만_최신_신청순으로_준다() {
		Booking first = save("BK20270105AAAA2222", temple, feb4Schedule, "템플스테이", "홍길동");
		Booking second = save("BK20270105BBBB3333", temple, feb11Schedule, "템플스테이", "김철수");
		save("BK20270105CCCC4444", otherTemple, feb4Schedule, "템플스테이", "이영희");
		flushAndClear();

		assertThat(search(condition(null, null, null, null, null, null)))
			.containsExactly(second.getUuid(), first.getUuid());
	}

	@Test
	void 프로그램명_예약번호_예약자_이름은_부분_일치로_거른다() {
		Booking hong = save("BK20270105AAAA2222", temple, feb4Schedule, "주말 템플스테이", "홍길동");
		Booking kim = save("BK20270105BBBB3333", temple, feb4Schedule, "사찰음식 체험", "김철수");
		flushAndClear();

		assertThat(search(condition("템플", null, null, null, null, null))).containsExactly(hong.getUuid());
		assertThat(search(condition(null, "BBB", null, null, null, null))).containsExactly(kim.getUuid());
		assertThat(search(condition(null, null, "길", null, null, null))).containsExactly(hong.getUuid());
		assertThat(search(condition(null, null, "%", null, null, null))).isEmpty();
	}

	@Test
	void 체험_날짜는_시작일_범위_양_끝을_포함해_거른다() {
		Booking feb4 = save("BK20270105AAAA2222", temple, feb4Schedule, "템플스테이", "홍길동");
		Booking feb11 = save("BK20270105BBBB3333", temple, feb11Schedule, "템플스테이", "김철수");
		flushAndClear();

		assertThat(search(condition(null, null, null, FEB_4, FEB_4, null))).containsExactly(feb4.getUuid());
		assertThat(search(condition(null, null, null, FEB_11, null, null))).containsExactly(feb11.getUuid());
		assertThat(search(condition(null, null, null, null, FEB_4, null))).containsExactly(feb4.getUuid());
		assertThat(search(condition(null, null, null, FEB_4, FEB_11, null)))
			.containsExactly(feb11.getUuid(), feb4.getUuid());
		assertThat(search(condition(null, null, null, LocalDate.of(2027, 3, 1), null, null))).isEmpty();
	}

	@Test
	void 상태를_주면_그_상태만_세고_준다() {
		save("BK20270105AAAA2222", temple, feb4Schedule, "템플스테이", "홍길동");
		Booking canceled = saveCanceled("BK20270105BBBB3333", UpdateByType.SYSTEM, "결제 기한 만료");
		flushAndClear();

		Page<Booking> page = bookingAdapter.searchTempleBookings(
			condition(null, null, null, null, null, BookingStatus.CANCELED), FIRST_PAGE);

		assertThat(page.getContent()).extracting(Booking::getUuid).containsExactly(canceled.getUuid());
		assertThat(page.getTotalElements()).isEqualTo(1);
	}

	@Test
	void 여러_예약의_취소_이력만_한_번에_읽는다() {
		Booking pending = save("BK20270105AAAA2222", temple, feb4Schedule, "템플스테이", "홍길동");
		Booking expired = saveCanceled("BK20270105BBBB3333", UpdateByType.SYSTEM, "결제 기한 만료");
		Booking byUser = saveCanceled("BK20270105CCCC4444", UpdateByType.USER, "일정 변경");
		flushAndClear();

		List<BookingStatusHistory> histories = bookingAdapter.listCancelHistories(
			List.of(pending.getId(), expired.getId(), byUser.getId()));

		assertThat(histories)
			.extracting(BookingStatusHistory::getBookingId, BookingStatusHistory::getUpdateByType,
				BookingStatusHistory::getChangeReason)
			.containsExactlyInAnyOrder(
				tuple(expired.getId(), UpdateByType.SYSTEM, "결제 기한 만료"),
				tuple(byUser.getId(), UpdateByType.USER, "일정 변경"));
	}

	private List<UUID> search(OperatorBookingSearchCondition condition) {
		return bookingAdapter.searchTempleBookings(condition, FIRST_PAGE).getContent().stream()
			.map(Booking::getUuid)
			.toList();
	}

	private OperatorBookingSearchCondition condition(String programTitle, String bookingNumber, String contactName,
		LocalDate from, LocalDate to, BookingStatus status) {
		return new OperatorBookingSearchCondition(temple, programTitle, bookingNumber, contactName, from, to, status);
	}

	private Booking saveCanceled(String bookingNumber, UpdateByType updateByType, String reason) {
		Booking booking = save(bookingNumber, temple, feb4Schedule, "템플스테이", "홍길동");
		booking.cancel();
		Booking canceled = bookingAdapter.save(booking);
		bookingAdapter.saveStatusHistory(BookingStatusHistory.record(canceled.getId(), BookingStatus.CANCELED,
			updateByType, null, reason));
		return canceled;
	}

	private Booking save(String bookingNumber, UUID templeUuid, UUID scheduleUuid, String programTitle,
		String contactName) {
		return bookingAdapter.save(Booking.placeBuilder()
			.bookingNumber(bookingNumber)
			.scheduleUuid(scheduleUuid)
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(templeUuid)
			.programTitle(programTitle)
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

	private void flushAndClear() {
		entityManager.flush();
		entityManager.clear();
	}
}
