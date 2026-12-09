package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.global.kafka.InvalidEventException;
import com.nirvana.bookingpayment.global.kafka.UnprocessableEventException;
import com.nirvana.bookingpayment.payment.application.port.in.HandleBookingRefundEventUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase.Outcome;
import com.nirvana.bookingpayment.payment.application.port.in.RequestCardRefundUseCase.Result;
import com.nirvana.bookingpayment.payment.application.port.out.BookingRefundEventPort;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentTransactionPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountClosurePort;
import com.nirvana.bookingpayment.payment.domain.enums.RefundType;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class HandleBookingRefundEventService implements HandleBookingRefundEventUseCase {
	private final BookingRefundEventPort events;
	private final PaymentTransactionPort payments;
	private final RequestCardRefundUseCase refunds;
	private final VirtualAccountClosurePort virtualAccounts;
	private final Clock clock;

	@Override
	@Transactional("paymentTransactionManager")
	public void handleCanceled(Canceled event) {
		if (!events.record(event.eventId(), "BookingCanceled")) {
			return;
		}
		if (event.refundAmount() < 0) {
			throw new InvalidEventException("BookingCanceled refundAmount must be nonnegative");
		}
		if (!events.closeTarget(event.bookingUuid())) {
			throw new IllegalStateException("Payment target missing for canceled booking " + event.bookingUuid());
		}
		payments.expireReadyAttempts(event.bookingUuid());
		virtualAccounts.requestCancellation(event.bookingUuid(), LocalDateTime.now(clock));
		if (event.refundAmount() == 0) {
			return;
		}
		var type = switch (event.cancelType()) {
			case USER -> RefundType.USER_CANCEL;
			case OPERATOR -> RefundType.OPERATOR_CANCEL;
			case EXPIRED -> RefundType.SYSTEM_CANCEL;
		};
		requireAccepted(refunds.requestForBooking(event.bookingUuid(), new RequestCardRefundUseCase.Command(
			event.paymentUuid(), event.refundAmount(), type, event.cancelRequestKey(), event.refundRate())));
	}

	@Override
	@Transactional("paymentTransactionManager")
	public void handleConfirmFailed(ConfirmFailed event) {
		if (!events.record(event.eventId(), "BookingConfirmFailed")) {
			return;
		}
		var result = switch (event.reason()) {
			case DUPLICATE -> refunds.requestRemaining(event.bookingUuid(), event.paymentUuid(), RefundType.DUPLICATE,
				"DUP:" + event.paymentUuid());
			case NOT_PAYABLE -> refunds.requestRemaining(event.bookingUuid(), event.paymentUuid(), RefundType.SYSTEM_CANCEL,
				"LATE:" + event.paymentUuid());
		};
		requireAccepted(result);
	}

	// 환불 접수가 거절되면 재시도하지 않고 DLT로 보내 관리자가 확인하게 한다. (통합본 15·16번)
	private void requireAccepted(Result result) {
		if (result.outcome() == Outcome.REJECTED) {
			throw new UnprocessableEventException("Booking event refund rejected: " + result.rejection());
		}
	}
}
