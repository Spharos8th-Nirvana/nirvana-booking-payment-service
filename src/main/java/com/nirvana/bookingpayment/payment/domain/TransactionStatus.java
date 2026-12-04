package com.nirvana.bookingpayment.payment.domain;

public enum TransactionStatus {
	READY, WAITING_DEPOSIT, UNKNOWN, SUCCEEDED, FAILED, CANCELED, EXPIRED,
	REQUESTED, WAITING_ACCOUNT, PROCESSING
}
