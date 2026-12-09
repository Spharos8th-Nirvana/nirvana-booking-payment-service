package com.nirvana.bookingpayment.payment.adapter.in.web;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.nirvana.bookingpayment.payment.application.service.ReceiveVirtualAccountDepositService;
import com.nirvana.internalauth.PublicAccess;

import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@ConditionalOnProperty(name = {"payment.virtual-account.enabled", "payment.virtual-account.webhook-enabled"},
	havingValue = "true")
@RequiredArgsConstructor
class TossDepositWebhookController {
	private final TossDepositWebhookSignature signature;
	private final ReceiveVirtualAccountDepositService deposits;
	private final JsonMapper json;
	private final Validator validator;

	@PublicAccess
	@PostMapping(path = {"/api/v1/payments/webhooks/toss", "/api/v1/payments/webhooks/toss/deposits"},
		consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> receive(
		@RequestHeader(value = "tosspayments-webhook-transmission-time", required = false) String transmissionTime,
		@RequestHeader(value = "tosspayments-webhook-signature", required = false) String signatures,
		@RequestBody byte[] body) {
		if (!signature.matches(body, transmissionTime, signatures)) {
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		DepositCallback request;
		try {
			request = json.readValue(body, DepositCallback.class);
		} catch (JacksonException exception) {
			return ResponseEntity.badRequest().build();
		}
		if (request == null || !validator.validate(request).isEmpty()) {
			return ResponseEntity.badRequest().build();
		}
		return deposits.receive(request.orderId(), request.secret())
			? ResponseEntity.ok().build() : ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
	}

	// 서명 검증에 원문 바이트가 필요하므로 역직렬화 직후 Bean Validation을 적용한다.
	@JsonIgnoreProperties(ignoreUnknown = true)
	private record DepositCallback(@NotBlank @Size(max = 64) String orderId,
		@NotBlank @Size(max = 50) String secret, @NotBlank String status) {
	}
}
