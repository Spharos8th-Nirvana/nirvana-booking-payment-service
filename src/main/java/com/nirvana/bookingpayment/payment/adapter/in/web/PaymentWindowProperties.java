package com.nirvana.bookingpayment.payment.adapter.in.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

// 값은 application.yml의 프로필별 payment.window에 적는다. (공통 = 로컬, aws = 배포)
@ConfigurationProperties("payment.window")
record PaymentWindowProperties(String successUrl, String failUrl) {
}
