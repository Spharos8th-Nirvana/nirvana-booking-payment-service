package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;

// 상태 이력 저장·조회가 되는지 H2로 확인한다.
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({JpaAuditingConfig.class, BookingStatusHistoryMapper.class})
class BookingStatusHistoryJpaRepositoryTest {

	@Autowired
	private BookingStatusHistoryJpaRepository repository;

	@Autowired
	private BookingStatusHistoryMapper mapper;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void 새_이력을_저장하고_조회하면_값이_같고_생성_시각이_채워진다() {
		BookingStatusHistory history = BookingStatusHistory.record(
			7L, BookingStatus.PENDING_PAYMENT, UpdateByType.USER, UUID.randomUUID(), null);

		Long id = repository.saveAndFlush(mapper.toJpaEntity(history)).getId();
		entityManager.clear();
		BookingStatusHistoryJpaEntity found = repository.findById(id).orElseThrow();

		assertThat(mapper.toDomain(found)).usingRecursiveComparison()
			.ignoringFields("id", "createdAt")
			.isEqualTo(history);
		assertThat(found.getCreatedAt()).isNotNull();
	}
}
