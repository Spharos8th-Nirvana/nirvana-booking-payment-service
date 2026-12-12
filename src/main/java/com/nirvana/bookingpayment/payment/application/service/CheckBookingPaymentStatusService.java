package com.nirvana.bookingpayment.payment.application.service;

import java.util.Comparator;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.in.CheckBookingPaymentStatusUseCase;
import com.nirvana.bookingpayment.payment.application.port.out.LoadBookingPaymentAttemptsPort;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CheckBookingPaymentStatusService implements CheckBookingPaymentStatusUseCase {

	// READY는 기한이 지나면 승인 요청이 거절되므로 결제가 일어날 수 없어 진행 중으로 보지 않는다.
	private static final Set<TransactionStatus> IN_PROGRESS_STATUSES = Set.of(
		TransactionStatus.APPROVING, TransactionStatus.UNKNOWN, TransactionStatus.WAITING_DEPOSIT);

	private final LoadBookingPaymentAttemptsPort attempts;

	// 예약이 확정을 거절한 성공 결제는 보상 환불 대상이라 유효한 성공으로 보지 않는다.
	// 그래야 결제대기로 남은 예약을 만료 배치가 취소하고 좌석을 돌려준다.
	@Override
	@Transactional(readOnly = true)
	public BookingPaymentStatus check(UUID bookingUuid) {
		var found = attempts.findPaymentAttempts(bookingUuid);
		var succeeded = found.stream().filter(attempt -> attempt.status() == TransactionStatus.SUCCEEDED).toList();
		var rejected = succeeded.isEmpty() ? Set.<UUID>of() : attempts.findBookingRejectedPayments(bookingUuid);
		var valid = succeeded.stream()
			.filter(attempt -> !rejected.contains(attempt.uuid()))
			.min(Comparator.comparing(PaymentTransaction::approvedAt,
				Comparator.nullsLast(Comparator.naturalOrder())));
		if (valid.isPresent()) {
			var payment = valid.get();
			return new BookingPaymentStatus(Status.VALID_SUCCESS, payment.uuid(), payment.approvedAt());
		}
		return found.stream()
			.filter(attempt -> IN_PROGRESS_STATUSES.contains(attempt.status()))
			.findFirst()
			.map(attempt -> new BookingPaymentStatus(Status.IN_PROGRESS, attempt.uuid(), null))
			.orElseGet(BookingPaymentStatus::none);
	}
}
