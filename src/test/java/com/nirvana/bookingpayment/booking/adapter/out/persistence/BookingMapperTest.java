package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;

// 매퍼가 모든 컬럼을 빠짐없이 옮기는지 Spring 없이 확인한다.
class BookingMapperTest {

	private final BookingMapper mapper = new BookingMapper();

	@Test
	void 도메인을_JPA_Entity로_바꿨다가_되돌려도_모든_값이_같다() {
		Booking booking = Booking.builder()
			.id(7L)
			.uuid(UUID.randomUUID())
			.bookingNumber("B20270105-0001")
			.scheduleUuid(UUID.randomUUID())
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.programTitle("템플스테이")
			.adultCount(2)
			.youthCount(1)
			.totalPrice(120_000)
			.status(BookingStatus.CONFIRMED)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.contactAge(35)
			.contactGender(Gender.FEMALE)
			.contactType(ParticipantType.ADULT)
			.contactCountryCode("KR")
			.contactRegion("서울")
			.contactEmail("user@example.com")
			.requestNote("채식 식단 요청")
			.expiresAt(LocalDateTime.of(2027, 1, 5, 4, 0, 0))
			.idempotencyKey("key-1")
			.policySetUuid(UUID.randomUUID())
			.confirmedPaymentUuid(UUID.randomUUID())
			.refundPolicySnapshot("[{\"deadlineDaysBefore\": 7, \"refundRate\": 100}]")
			.version(3)
			.build();

		BookingJpaEntity entity = mapper.toJpaEntity(booking);
		Booking restored = mapper.toDomain(entity);

		assertThat(entity).usingRecursiveComparison()
			.ignoringFields("createdAt", "updatedAt")
			.isEqualTo(booking);
		assertThat(restored).usingRecursiveComparison().isEqualTo(booking);
	}
}
