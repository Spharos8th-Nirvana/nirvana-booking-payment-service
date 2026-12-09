package com.nirvana.bookingpayment.payment.application.service;

import java.time.Duration;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.payment.application.port.out.LookupApprovalRecoveryPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupApprovalRecoveryPort.Snapshot;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentApprovalRecoveryPort.Claim;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecoverPaymentApprovalsService {
	private static final int MAX_PER_RUN = 50;
	private static final long RUN_BUDGET_NANOS = Duration.ofSeconds(30).toNanos();

	private final PaymentApprovalRecoveryTransactions recovery;
	private final LookupApprovalRecoveryPort gateway;

	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.NEVER)
	public void recoverPending() {
		long startedAt = System.nanoTime();
		for (int i = 0; i < MAX_PER_RUN && System.nanoTime() - startedAt < RUN_BUDGET_NANOS; i++) {
			var next = recovery.claimNext();
			if (next.isEmpty()) {
				return;
			}
			var claim = next.orElseThrow();
			recovery.apply(claim, lookup(claim));
		}
	}

	private Optional<Snapshot> lookup(Claim claim) {
		try {
			return gateway.findForRecovery(claim.payment().orderId(), claim.paymentKey());
		} catch (RestClientException | IllegalStateException exception) {
			log.warn("Toss approval recovery lookup failed: paymentUuid={}, errorType={}", claim.payment().uuid(),
				exception.getClass().getSimpleName());
			return Optional.empty();
		}
	}
}
