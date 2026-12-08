package com.nirvana.bookingpayment.payment.domain;

import java.time.Instant;

public record VirtualAccountDetails(String bankCode, String accountNumber, String holderName, Instant dueDate) {
}
