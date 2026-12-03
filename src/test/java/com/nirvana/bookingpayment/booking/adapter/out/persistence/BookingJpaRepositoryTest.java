package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 도메인 → 매퍼 → JPA Entity 저장·조회가 되는지 H2로 확인한다. 실제 DDL 일치는 로컬 MySQL validate로 본다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingMapper.class})
class BookingJpaRepositoryTest {

	private static final LocalDateTime APPROVED_AT = LocalDateTime.of(2027, 1, 5, 2, 0, 0);

	@Autowired
	private BookingJpaRepository repository;

	@Autowired
	private BookingMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 새_예약을_저장하고_조회하면_값이_같고_version은_0이다() {
		Booking booking = placeBooking();

		Long id = repository.saveAndFlush(mapper.toJpaEntity(booking)).getId();
		entityManager.clear();
		BookingJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(mapper.toDomain(found)).usingRecursiveComparison()
			.ignoringFields("id", "version")
			.isEqualTo(booking);
		assertThat(found.getVersion()).isZero();
		assertThat(found.getCreatedAt()).isNotNull();
		assertThat(found.getUpdatedAt()).isNotNull();
	}

	@Test
	void 도메인에서_확정한_예약을_저장하면_상태와_결제_UUID가_반영되고_version이_오른다() {
		Long id = saveNewBooking();
		Booking booking = mapper.toDomain(repository.findById(id).orElseThrow());
		entityManager.clear();
		UUID paymentUuid = UUID.randomUUID();

		booking.confirm(paymentUuid, APPROVED_AT);
		repository.saveAndFlush(mapper.toJpaEntity(booking));
		entityManager.clear();
		BookingJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(found.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
		assertThat(found.getConfirmedPaymentUuid()).isEqualTo(paymentUuid);
		assertThat(found.getVersion()).isEqualTo(1);
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void 먼저_읽은_옛_버전으로_저장하면_낙관적_잠금으로_거절한다() {
		Long id = saveNewBooking();
		Booking first = mapper.toDomain(repository.findById(id).orElseThrow());
		Booking stale = mapper.toDomain(repository.findById(id).orElseThrow());
		entityManager.clear();

		first.confirm(UUID.randomUUID(), APPROVED_AT);
		repository.saveAndFlush(mapper.toJpaEntity(first));
		entityManager.clear();
		stale.cancel();

		assertThatThrownBy(() -> repository.saveAndFlush(mapper.toJpaEntity(stale)))
			.isInstanceOf(ObjectOptimisticLockingFailureException.class);
	}

	private Long saveNewBooking() {
		Long id = repository.saveAndFlush(mapper.toJpaEntity(placeBooking())).getId();
		entityManager.clear();
		return id;
	}

	private Booking placeBooking() {
		return Booking.placeBuilder()
			.bookingNumber("B20270105-0001")
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("템플스테이")
			.adultCount(2)
			.youthCount(0)
			.totalPrice(100_000)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.contactCountryCode("KR")
			.idempotencyKey("key-1")
			.policySetUuid(UUID.randomUUID())
			.refundPolicySnapshot("[{\"deadlineDaysBefore\":7,\"refundRate\":100}]")
			.placedAt(LocalDateTime.of(2027, 1, 5, 1, 0, 0))
			.build();
	}
}
