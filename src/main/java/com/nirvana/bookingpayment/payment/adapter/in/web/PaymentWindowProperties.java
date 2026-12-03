package com.nirvana.bookingpayment.payment.adapter.in.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("payment.window")
record PaymentWindowProperties(
	@DefaultValue("http://localhost:3000/payments/success") String successUrl,
	@DefaultValue("http://localhost:3000/payments/fail") String failUrl
) {
}
