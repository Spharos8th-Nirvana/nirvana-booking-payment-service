package com.nirvana.bookingpayment.payment.application.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class VirtualAccountSecretEncryption {

	private final SecretKeySpec key;
	private final SecureRandom random = new SecureRandom();

	VirtualAccountSecretEncryption(@Value("${payment.virtual-account.enabled:false}") boolean enabled,
		@Value("${payment.virtual-account.encryption-key:}") String encodedKey) {
		if (!enabled && encodedKey.isBlank()) {
			this.key = null;
			return;
		}
		byte[] decoded;
		try {
			decoded = Base64.getDecoder().decode(encodedKey);
		} catch (IllegalArgumentException invalidKey) {
			throw new IllegalStateException("PAYMENT_ENCRYPTION_KEY must contain a Base64-encoded 32-byte key");
		}
		if (decoded.length != 32) {
			throw new IllegalStateException("PAYMENT_ENCRYPTION_KEY must contain a Base64-encoded 32-byte key");
		}
		this.key = new SecretKeySpec(decoded, "AES");
	}

	String encrypt(String secret) {
		byte[] iv = new byte[12];
		random.nextBytes(iv);
		try {
			var cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
			var encrypted = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
			var encoder = Base64.getEncoder();
			return "v1:" + encoder.encodeToString(iv) + ":" + encoder.encodeToString(encrypted);
		} catch (GeneralSecurityException exception) {
			throw new IllegalStateException("Payment field encryption failed", exception);
		}
	}

	boolean isConfigured() {
		return key != null;
	}

	// 환불 계좌번호처럼 문자열로 쓰는 값을 복호화한다.
	String decrypt(String encoded) {
		return new String(decryptBytes(encoded), StandardCharsets.UTF_8);
	}

	// 웹훅 secret처럼 상수 시간 비교에 쓰는 값은 바이트 그대로 돌려준다.
	byte[] decryptBytes(String encoded) {
		var parts = encoded.split(":", -1);
		if (parts.length != 3 || !"v1".equals(parts[0])) {
			throw new IllegalStateException("Invalid payment ciphertext format");
		}
		try {
			var decoder = Base64.getDecoder();
			var cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, decoder.decode(parts[1])));
			return cipher.doFinal(decoder.decode(parts[2]));
		} catch (GeneralSecurityException | IllegalArgumentException exception) {
			throw new IllegalStateException("Payment field decryption failed", exception);
		}
	}
}
