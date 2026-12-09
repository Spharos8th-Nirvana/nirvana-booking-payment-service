package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.LookupVirtualAccountDepositPort.DepositSnapshot;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort.DepositCheck;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class CheckVirtualAccountDepositsService {
	private final VirtualAccountDepositPort deposits;
	private final LookupVirtualAccountDepositPort gateway;
	private final ApplyVirtualAccountDepositService results;
	private final Clock clock;

	public void checkDueDeposits() {
		for (var check : deposits.findDue(LocalDateTime.now(clock))) {
			results.apply(check, lookup(check));
		}
	}

	private Optional<DepositSnapshot> lookup(DepositCheck check) {
		try {
			return gateway.findDeposit(check.paymentKey());
		} catch (RestClientException | IllegalStateException exception) {
			log.warn("Toss deposit lookup failed: paymentId={}, errorType={}", check.paymentId(),
				exception.getClass().getSimpleName());
			return Optional.empty();
		}
	}
}
