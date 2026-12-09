package com.nirvana.bookingpayment.payment.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountDepositPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ReceiveVirtualAccountDepositService {
	private final VirtualAccountDepositPort deposits;
	private final VirtualAccountSecretEncryption encryption;
	private final Clock clock;

	@Transactional("paymentTransactionManager")
	public boolean receive(String orderId, String secret) {
		var account = deposits.lockByOrderId(orderId).orElse(null);
		if (account == null || account.encryptedSecret() == null
			|| !MessageDigest.isEqual(encryption.decryptBytes(account.encryptedSecret()),
				secret.getBytes(StandardCharsets.UTF_8))) {
			return false;
		}
		deposits.schedule(account.paymentId(), UUID.randomUUID().toString(), LocalDateTime.now(clock));
		return true;
	}
}
