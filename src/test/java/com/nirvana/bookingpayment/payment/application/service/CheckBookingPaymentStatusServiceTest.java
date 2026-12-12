package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase.BookingPaymentStatus;
import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase.Status;
import com.nirvana.bookingpayment.payment.application.port.out.LoadBookingPaymentAttemptsPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

class CheckBookingPaymentStatusServiceTest {

	private static final UUID BOOKING = UUID.randomUUID();
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 3, 0);

	private final LoadBookingPaymentAttemptsPort attempts = mock(LoadBookingPaymentAttemptsPort.class);
	private final CheckBookingPaymentStatusService service = new CheckBookingPaymentStatusService(attempts);

	@Test
	void 결제_시도가_없으면_NONE() {
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of());

		assertThat(service.check(BOOKING)).isEqualTo(BookingPaymentStatus.none());
	}

	@ParameterizedTest
	@EnumSource(value = TransactionStatus.class, names = {"READY", "FAILED", "EXPIRED", "CANCELED"})
	void 진행_중이거나_성공한_거래가_없으면_NONE(TransactionStatus status) {
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(attempt(status, null)));

		assertThat(service.check(BOOKING)).isEqualTo(BookingPaymentStatus.none());
	}

	@ParameterizedTest
	@EnumSource(value = TransactionStatus.class, names = {"APPROVING", "UNKNOWN", "WAITING_DEPOSIT"})
	void 결과가_정해지지_않은_거래가_있으면_IN_PROGRESS(TransactionStatus status) {
		var pending = attempt(status, null);
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(attempt(TransactionStatus.FAILED, null), pending));

		assertThat(service.check(BOOKING))
			.isEqualTo(new BookingPaymentStatus(Status.IN_PROGRESS, pending.uuid(), null));
	}

	@Test
	void 성공_거래가_있으면_진행_중_거래보다_우선해_VALID_SUCCESS() {
		var succeeded = attempt(TransactionStatus.SUCCEEDED, NOW);
		when(attempts.findPaymentAttempts(BOOKING))
			.thenReturn(List.of(attempt(TransactionStatus.UNKNOWN, null), succeeded));

		assertThat(service.check(BOOKING))
			.isEqualTo(new BookingPaymentStatus(Status.VALID_SUCCESS, succeeded.uuid(), NOW));
	}

	@Test
	void 성공_거래가_여럿이면_가장_먼저_승인된_거래를_돌려준다() {
		var later = attempt(TransactionStatus.SUCCEEDED, NOW.plusMinutes(5));
		var earlier = attempt(TransactionStatus.SUCCEEDED, NOW);
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(later, earlier));

		assertThat(service.check(BOOKING))
			.isEqualTo(new BookingPaymentStatus(Status.VALID_SUCCESS, earlier.uuid(), NOW));
	}

	@Test
	void 예약이_확정을_거절한_성공_결제만_있으면_NONE() {
		var rejected = attempt(TransactionStatus.SUCCEEDED, NOW);
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(rejected));
		when(attempts.findBookingRejectedPayments(BOOKING)).thenReturn(Set.of(rejected.uuid()));

		assertThat(service.check(BOOKING)).isEqualTo(BookingPaymentStatus.none());
	}

	@Test
	void 거절된_성공_결제는_건너뛰고_남은_진행_중_거래로_IN_PROGRESS() {
		var rejected = attempt(TransactionStatus.SUCCEEDED, NOW);
		var pending = attempt(TransactionStatus.UNKNOWN, null);
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(rejected, pending));
		when(attempts.findBookingRejectedPayments(BOOKING)).thenReturn(Set.of(rejected.uuid()));

		assertThat(service.check(BOOKING))
			.isEqualTo(new BookingPaymentStatus(Status.IN_PROGRESS, pending.uuid(), null));
	}

	@Test
	void 거절된_결제보다_늦게_승인됐어도_유효한_성공_결제를_돌려준다() {
		var rejected = attempt(TransactionStatus.SUCCEEDED, NOW);
		var valid = attempt(TransactionStatus.SUCCEEDED, NOW.plusMinutes(5));
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(rejected, valid));
		when(attempts.findBookingRejectedPayments(BOOKING)).thenReturn(Set.of(rejected.uuid()));

		assertThat(service.check(BOOKING))
			.isEqualTo(new BookingPaymentStatus(Status.VALID_SUCCESS, valid.uuid(), NOW.plusMinutes(5)));
	}

	@Test
	void 성공_결제가_없으면_거절_결제를_조회하지_않는다() {
		when(attempts.findPaymentAttempts(BOOKING)).thenReturn(List.of(attempt(TransactionStatus.FAILED, null)));

		service.check(BOOKING);

		verify(attempts, never()).findBookingRejectedPayments(BOOKING);
	}

	private PaymentTransaction attempt(TransactionStatus status, LocalDateTime approvedAt) {
		var uuid = UUID.randomUUID();
		return new PaymentTransaction(uuid, BOOKING, UUID.randomUUID(), uuid.toString(), TransactionType.PAYMENT,
			PaymentMethod.CARD, 80_000, status, uuid.toString(), NOW.plusHours(1), approvedAt, NOW);
	}
}
