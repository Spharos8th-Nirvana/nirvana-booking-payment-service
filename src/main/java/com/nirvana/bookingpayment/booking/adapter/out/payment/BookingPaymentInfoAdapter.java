package com.nirvana.bookingpayment.booking.adapter.out.payment;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentInfoPort;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase.TransactionItem;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

import lombok.RequiredArgsConstructor;

// 결제 모듈의 기존 조회(예약별 결제 거래, 발급된 가상계좌)를 내부 메서드로 불러 결제 정보를 만든다. (BK-22)
@Component
@RequiredArgsConstructor
class BookingPaymentInfoAdapter implements LoadBookingPaymentInfoPort {

	// 결제 재시도로 거래가 쌓여도 최근 결제 시도를 찾을 만큼 넉넉히 읽는다.
	private static final int MAX_TRANSACTIONS = 100;

	private final ListBookingPaymentsUseCase listBookingPayments;
	private final IssueVirtualAccountUseCase issueVirtualAccount;

	@Override
	public Optional<BookingPaymentInfo> findPaymentInfo(UUID bookingUuid, UUID userUuid, UUID confirmedPaymentUuid) {
		return listBookingPayments.list(bookingUuid, null, true, 0, MAX_TRANSACTIONS).items().stream()
			.filter(item -> item.transactionType() == TransactionType.PAYMENT)
			.filter(item -> confirmedPaymentUuid == null || item.transactionUuid().equals(confirmedPaymentUuid))
			.findFirst()
			.map(item -> toPaymentInfo(item, userUuid));
	}

	private BookingPaymentInfo toPaymentInfo(TransactionItem item, UUID userUuid) {
		return new BookingPaymentInfo(item.transactionUuid(), item.method().name(), item.amount(),
			item.status().name(), findDepositDueAt(item, userUuid));
	}

	// 가상계좌 조회는 입금 대기 중이고 기한이 남은 계좌만 준다.
	private LocalDateTime findDepositDueAt(TransactionItem item, UUID userUuid) {
		if (item.method() != PaymentMethod.VIRTUAL_ACCOUNT) {
			return null;
		}
		return issueVirtualAccount.findIssuedAccount(item.transactionUuid(), userUuid)
			.map(VirtualAccountDetails::dueDate)
			.map(dueDate -> LocalDateTime.ofInstant(dueDate, ZoneOffset.UTC))
			.orElse(null);
	}
}
