package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;

// 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class BookingStatusHistoryMapperTest {

	private final BookingStatusHistoryMapper mapper = new BookingStatusHistoryMapper();

	@Test
	void 도메인을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		BookingStatusHistory history = BookingStatusHistory.builder()
			.id(5L)
			.bookingId(7L)
			.updateByType(UpdateByType.OPERATOR)
			.updateBy(UUID.randomUUID())
			.status(BookingStatus.CANCELED)
			.changeReason("OPERATOR_CANCEL")
			.build();

		BookingStatusHistoryJpaEntity entity = mapper.toJpaEntity(history);
		BookingStatusHistory restored = mapper.toDomain(entity);

		assertThat(entity).usingRecursiveComparison()
			.ignoringFields("createdAt")
			.isEqualTo(history);
		assertThat(restored).usingRecursiveComparison().isEqualTo(history);
	}

	@Test
	void 시스템_변경_이력은_변경_주체가_비어_있는_JPA_Entity가_된다() {
		BookingStatusHistory history = BookingStatusHistory.record(
			7L, BookingStatus.CANCELED, UpdateByType.SYSTEM, null, "PAYMENT_EXPIRED");

		BookingStatusHistoryJpaEntity entity = mapper.toJpaEntity(history);

		assertThat(entity.getId()).isNull();
		assertThat(entity.getUpdateBy()).isNull();
	}
}
