package com.nirvana.bookingpayment.booking.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 재고 규칙을 Spring·DB 없이 확인한다.
class ScheduleInventoryTest {

	private static final int CAPACITY = 10;
	private static final LocalDate START_DATE = LocalDate.of(2027, 1, 5);

	@Test
	void 새_재고는_예약_좌석_0_판매중_판매버전_1로_만든다() {
		ScheduleInventory inventory = createInventory(CAPACITY);

		assertThat(inventory.getId()).isNull();
		assertThat(inventory.getVersion()).isNull();
		assertThat(inventory.getReservedCount()).isZero();
		assertThat(inventory.isBookable()).isTrue();
		assertThat(inventory.getSaleVersion()).isEqualTo(1);
		assertThat(inventory.calculateRemainingSeats()).isEqualTo(CAPACITY);
	}

	@Test
	void 정원이_1보다_작으면_재고를_만들_수_없다() {
		assertThatThrownBy(() -> createInventory(0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 요청한_프로그램의_회차면_통과한다() {
		ScheduleInventory inventory = restoreInventory(true);

		inventory.validateBelongsTo(inventory.getProgramUuid());
	}

	@Test
	void 다른_프로그램의_회차면_SCHEDULE_NOT_FOUND로_거절한다() {
		ScheduleInventory inventory = restoreInventory(true);

		assertThatThrownBy(() -> inventory.validateBelongsTo(UUID.randomUUID()))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.SCHEDULE_NOT_FOUND);
	}

	@Test
	void bookable이_false여도_요청한_프로그램의_회차면_통과한다() {
		ScheduleInventory inventory = restoreInventory(false);

		inventory.validateBelongsTo(inventory.getProgramUuid());
	}

	@Test
	void 잔여_인원은_정원에서_예약_좌석을_뺀_값이다() {
		assertThat(inventoryWithReserved(3).calculateRemainingSeats()).isEqualTo(7);
	}

	@Test
	void 인원이_1보다_작으면_반환을_거절한다() {
		ScheduleInventory inventory = createInventory(CAPACITY);

		assertThatThrownBy(() -> inventory.releaseSeats(0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> inventory.releaseSeats(-1)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 좌석을_반환하면_예약_좌석이_준다() {
		ScheduleInventory inventory = inventoryWithReserved(5);

		inventory.releaseSeats(2);

		assertThat(inventory.getReservedCount()).isEqualTo(3);
	}

	@Test
	void 예약_좌석보다_많이_반환해도_0_아래로_내려가지_않는다() {
		ScheduleInventory inventory = inventoryWithReserved(2);

		inventory.releaseSeats(5);

		assertThat(inventory.getReservedCount()).isZero();
	}

	@Test
	void 더_큰_정원을_받으면_정원이_늘어난다() {
		ScheduleInventory inventory = createInventory(CAPACITY);

		boolean increased = inventory.updateCapacity(15);

		assertThat(increased).isTrue();
		assertThat(inventory.getCapacity()).isEqualTo(15);
	}

	@Test
	void 더_작은_정원을_받으면_저장된_정원을_유지한다() {
		ScheduleInventory inventory = createInventory(CAPACITY);

		boolean increased = inventory.updateCapacity(4);

		assertThat(increased).isFalse();
		assertThat(inventory.getCapacity()).isEqualTo(CAPACITY);
	}

	@Test
	void 같은_정원을_받으면_늘지_않은_것으로_본다() {
		ScheduleInventory inventory = createInventory(CAPACITY);

		assertThat(inventory.updateCapacity(CAPACITY)).isFalse();
		assertThat(inventory.getCapacity()).isEqualTo(CAPACITY);
	}

	@Test
	void 새_재고는_회차_종료_시각을_그대로_가진다() {
		LocalDateTime endsAt = LocalDateTime.of(2027, 1, 6, 3, 0);

		ScheduleInventory inventory = ScheduleInventory.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
			START_DATE, endsAt, CAPACITY);

		assertThat(inventory.getEndsAt()).isEqualTo(endsAt);
	}

	private ScheduleInventory createInventory(int capacity) {
		return ScheduleInventory.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), START_DATE, null,
			capacity);
	}

	private ScheduleInventory inventoryWithReserved(int reservedCount) {
		return ScheduleInventory.builder()
			.id(1L)
			.scheduleUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(START_DATE)
			.capacity(CAPACITY)
			.saleVersion(1)
			.reservedCount(reservedCount)
			.bookable(true)
			.version(0)
			.build();
	}

	private ScheduleInventory restoreInventory(boolean bookable) {
		return ScheduleInventory.builder()
			.id(1L)
			.scheduleUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(UUID.randomUUID())
			.startDate(START_DATE)
			.capacity(CAPACITY)
			.saleVersion(1)
			.bookable(bookable)
			.version(0)
			.build();
	}
}
