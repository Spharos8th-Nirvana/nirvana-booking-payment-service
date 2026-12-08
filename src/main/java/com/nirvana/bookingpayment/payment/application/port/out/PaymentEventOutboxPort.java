package com.nirvana.bookingpayment.payment.application.port.out;

import com.nirvana.bookingpayment.payment.domain.PaymentSucceeded;
import com.nirvana.bookingpayment.payment.domain.PaymentNotification;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;

// 상태 변경과 이벤트가 어긋나지 않게 호출한 트랜잭션에 함께 적고, Kafka 발행은 커밋 뒤 발행기가 한다.
public interface PaymentEventOutboxPort {

	void append(PaymentSucceeded event);

	void appendVirtualAccountIssued(VirtualAccountIssued event);

	void appendNotification(PaymentNotification event);
}
