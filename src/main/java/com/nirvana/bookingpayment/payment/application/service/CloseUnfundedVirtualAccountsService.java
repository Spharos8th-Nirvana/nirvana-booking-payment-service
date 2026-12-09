package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.payment.application.port.out.CancelUnfundedVirtualAccountPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountClosurePort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountClosurePort.Candidate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class CloseUnfundedVirtualAccountsService {
	private static final int PAGE_SIZE = 50;

	private final VirtualAccountClosurePort closures;
	private final LookupVirtualAccountDepositPort lookup;
	private final CancelUnfundedVirtualAccountPort gateway;
	private final ApplyVirtualAccountDepositService results;
	private final Clock clock;

	public void closeDueAccounts() {
		var now = LocalDateTime.now(clock);
		long afterId = 0;
		while (true) {
			var candidates = closures.findCandidates(now, afterId, PAGE_SIZE);
			if (candidates.isEmpty()) {
				return;
			}
			candidates.forEach(this::checkCandidate);
			afterId = candidates.getLast().id();
		}
	}

	private void checkCandidate(Candidate candidate) {
		if (candidate.paymentKey() == null) {
			log.warn("Missing payment key for virtual account closure: paymentId={}", candidate.id());
			return;
		}
		try {
			var snapshot = lookup.findDeposit(candidate.paymentKey()).orElse(null);
			if (snapshot == null || !ApplyVirtualAccountDepositService.matches(
				candidate.payment(), candidate.paymentKey(), snapshot)) {
				log.warn("Unable to verify virtual account closure: paymentId={}", candidate.id());
				return;
			}
			if (candidate.cancellationRequested() && "WAITING_FOR_DEPOSIT".equals(snapshot.status())
				&& snapshot.approvedAt() == null) {
				snapshot = gateway.cancelUnfunded(candidate.paymentKey(), "VA-CANCEL:" + candidate.payment().uuid());
			}
			results.applyClosure(candidate, snapshot);
		} catch (RestClientException | IllegalStateException exception) {
			log.warn("Virtual account closure will be checked again: paymentId={}, errorType={}",
				candidate.id(), exception.getClass().getSimpleName());
		}
	}
}
