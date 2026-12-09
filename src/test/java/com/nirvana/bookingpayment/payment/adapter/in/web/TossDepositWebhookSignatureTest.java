package com.nirvana.bookingpayment.payment.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class TossDepositWebhookSignatureTest {
	@Test
	void verifiesRawBodyAndRejectsExpiredOrMissingHeaders() throws Exception {
		String now = "2026-12-05T03:00:00Z";
		var verifier = new TossDepositWebhookSignature(Clock.fixed(Instant.parse(now), ZoneOffset.UTC),
			"00".repeat(32));
		var body = "{\"status\":\"DONE\"}".getBytes(StandardCharsets.UTF_8);

		assertThat(verifier.matches(body, now, "v1:invalid, " + sign(body, now))).isTrue();
		assertThat(verifier.matches("{}".getBytes(StandardCharsets.UTF_8), now, sign(body, now))).isFalse();
		String expired = "2026-12-05T02:54:59Z";
		assertThat(verifier.matches(body, expired, sign(body, expired))).isFalse();
		assertThat(verifier.matches(body, now, null)).isFalse();
	}

	private static String sign(byte[] body, String time) throws Exception {
		var hmac = Mac.getInstance("HmacSHA256");
		hmac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
		String message = new String(body, StandardCharsets.UTF_8) + ":" + time;
		return "v1:" + Base64.getEncoder().encodeToString(hmac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
	}
}
