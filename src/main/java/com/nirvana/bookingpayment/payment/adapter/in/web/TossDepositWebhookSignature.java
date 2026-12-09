package com.nirvana.bookingpayment.payment.adapter.in.web;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = {"payment.virtual-account.enabled", "payment.virtual-account.webhook-enabled"},
	havingValue = "true")
class TossDepositWebhookSignature {
	private static final String HMAC = "HmacSHA256";
	private static final Duration MAX_TIME_SKEW = Duration.ofMinutes(5);

	private final Clock clock;
	private final SecretKeySpec key;

	TossDepositWebhookSignature(Clock clock, @Value("${payment.toss.webhook-security-key:}") String securityKey) {
		this.clock = clock;
		if (securityKey.length() != 64) {
			throw new IllegalStateException("Toss webhook security key must contain 64 hex characters");
		}
		this.key = new SecretKeySpec(HexFormat.of().parseHex(securityKey), HMAC);
	}

	boolean matches(byte[] body, String transmissionTime, String signatures) {
		if (transmissionTime == null || signatures == null || !isRecent(transmissionTime)) {
			return false;
		}
		byte[] expected = sign(body, transmissionTime);
		for (String signature : signatures.split(",")) {
			String value = signature.strip();
			if (value.startsWith("v1:") && matches(expected, value.substring(3))) {
				return true;
			}
		}
		return false;
	}

	private boolean isRecent(String transmissionTime) {
		try {
			return Duration.between(Instant.parse(transmissionTime), clock.instant()).abs().compareTo(MAX_TIME_SKEW) <= 0;
		} catch (DateTimeParseException exception) {
			return false;
		}
	}

	private byte[] sign(byte[] body, String transmissionTime) {
		try {
			var mac = Mac.getInstance(HMAC);
			mac.init(key);
			mac.update(body);
			return mac.doFinal((":" + transmissionTime).getBytes(StandardCharsets.UTF_8));
		} catch (GeneralSecurityException exception) {
			throw new IllegalStateException("Toss deposit webhook signature verification failed", exception);
		}
	}

	private static boolean matches(byte[] expected, String signature) {
		try {
			return MessageDigest.isEqual(expected, Base64.getDecoder().decode(signature));
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}
}
