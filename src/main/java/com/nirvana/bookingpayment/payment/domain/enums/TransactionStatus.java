package com.nirvana.bookingpayment.payment.domain.enums;

public enum TransactionStatus {
	READY, APPROVING, WAITING_DEPOSIT, UNKNOWN, SUCCEEDED, FAILED, CANCELED, EXPIRED,
	REQUESTED, WAITING_ACCOUNT, PROCESSING
}
