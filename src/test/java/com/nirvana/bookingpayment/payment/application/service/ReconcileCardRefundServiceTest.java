package com.nirvana.bookingpayment.payment.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.payment.application.port.out.CardRefundExecutionPort.Work;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundReconciliationPort;
import com.nirvana.bookingpayment.payment.application.port.out.CardRefundReconciliationPort.Candidate;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort.Cancellation;
import com.nirvana.bookingpayment.payment.application.port.out.LookupCardPaymentPort.CardPaymentSnapshot;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

class ReconcileCardRefundServiceTest {

	@Test
	void completesOnlyAnUnambiguousCancellationForTheSameRefundAttempt() {
		var refunds = mock(CardRefundReconciliationPort.class);
		var gateway = mock(LookupCardPaymentPort.class);
		var matched = new Work(UUID.randomUUID(), "matched", 1000, 0);
		var missing = new Work(UUID.randomUUID(), "missing", 1000, 1);
		var ambiguous = new Work(UUID.randomUUID(), "ambiguous", 1000, 0);
		when(refunds.findPending(eq(0L), any(), eq(50))).thenReturn(List.of(
			new Candidate(1, matched), new Candidate(2, missing), new Candidate(3, ambiguous)));
		when(gateway.findByPaymentKey("matched")).thenReturn(snapshot(matched,
			new Cancellation("other", "예약 결제 환불", 1000),
			new Cancellation("match", matched.cancellationReason(), 1000)));
		when(gateway.findByPaymentKey("missing")).thenReturn(snapshot(missing,
			new Cancellation("older", new Work(missing.refundUuid(), "missing", 1000, 0).cancellationReason(), 1000),
			new Cancellation("wrong-amount", missing.cancellationReason(), 2000)));
		when(gateway.findByPaymentKey("ambiguous")).thenReturn(snapshot(ambiguous,
			new Cancellation("a", ambiguous.cancellationReason(), 1000),
			new Cancellation("b", ambiguous.cancellationReason(), 1000)));

		new ReconcileCardRefundService(refunds, gateway).reconcilePending();

		verify(refunds).findPending(eq(0L), any(), eq(50));
		verify(refunds).complete(matched.refundUuid(), "match");
		verifyNoMoreInteractions(refunds);
	}

	private Optional<CardPaymentSnapshot> snapshot(Work work, Cancellation... cancellations) {
		return Optional.of(new CardPaymentSnapshot(work.paymentKey(), "order", 10000,
			TransactionStatus.SUCCEEDED, null, List.of(cancellations)));
	}
}
