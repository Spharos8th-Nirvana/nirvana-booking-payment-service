package com.nirvana.bookingpayment.booking.adapter.out.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.payment.application.port.in.IssueVirtualAccountUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase.TransactionItem;
import com.nirvana.bookingpayment.payment.application.port.in.ListBookingPaymentsUseCase.TransactionList;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

// 운영자 예약 상세의 결제 정보가 확정 결제 또는 최근 결제 시도에서 나오고, 가상계좌면 입금 기한을 붙이는지 본다. (BK-22)
class BookingPaymentInfoAdapterTest {

	private static final UUID BOOKING_UUID = UUID.randomUUID();
	private static final UUID USER_UUID = UUID.randomUUID();
	private static final LocalDateTime CREATED_AT = LocalDateTime.of(2027, 1, 5, 1, 0);

	private final ListBookingPaymentsUseCase listBookingPayments = mock(ListBookingPaymentsUseCase.class);
	private final IssueVirtualAccountUseCase issueVirtualAccount = mock(IssueVirtualAccountUseCase.class);
	private final BookingPaymentInfoAdapter adapter = new BookingPaymentInfoAdapter(listBookingPayments,
		issueVirtualAccount);

	@Test
	void 확정_결제가_있으면_그_결제를_주고_카드면_입금_기한은_없다() {
		TransactionItem refund = item(TransactionType.REFUND, PaymentMethod.CARD, TransactionStatus.SUCCEEDED);
		TransactionItem confirmed = item(TransactionType.PAYMENT, PaymentMethod.CARD, TransactionStatus.SUCCEEDED);
		TransactionItem failed = item(TransactionType.PAYMENT, PaymentMethod.CARD, TransactionStatus.FAILED);
		givenTransactions(refund, failed, confirmed);

		Optional<BookingPaymentInfo> info = adapter.findPaymentInfo(BOOKING_UUID, USER_UUID,
			confirmed.transactionUuid());

		assertThat(info).contains(new BookingPaymentInfo(confirmed.transactionUuid(), "CARD", 80_000, "SUCCEEDED",
			null));
		verifyNoInteractions(issueVirtualAccount);
	}

	@Test
	void 확정_결제가_없으면_최근_결제_시도를_주고_가상계좌면_입금_기한을_UTC로_붙인다() {
		TransactionItem latest = item(TransactionType.PAYMENT, PaymentMethod.VIRTUAL_ACCOUNT,
			TransactionStatus.WAITING_DEPOSIT);
		TransactionItem older = item(TransactionType.PAYMENT, PaymentMethod.CARD, TransactionStatus.FAILED);
		givenTransactions(latest, older);
		when(issueVirtualAccount.findIssuedAccount(latest.transactionUuid(), USER_UUID)).thenReturn(Optional.of(
			new VirtualAccountDetails("088", "1234567890", "홍길동", Instant.parse("2027-01-05T04:00:00Z"))));

		Optional<BookingPaymentInfo> info = adapter.findPaymentInfo(BOOKING_UUID, USER_UUID, null);

		assertThat(info).contains(new BookingPaymentInfo(latest.transactionUuid(), "VIRTUAL_ACCOUNT", 80_000,
			"WAITING_DEPOSIT", LocalDateTime.of(2027, 1, 5, 4, 0)));
	}

	@Test
	void 결제_거래가_없으면_비어_있다() {
		givenTransactions();

		assertThat(adapter.findPaymentInfo(BOOKING_UUID, USER_UUID, null)).isEmpty();
	}

	private void givenTransactions(TransactionItem... items) {
		when(listBookingPayments.list(BOOKING_UUID, null, true, 0, 100))
			.thenReturn(new TransactionList(List.of(items), 0, 100, items.length));
	}

	private static TransactionItem item(TransactionType type, PaymentMethod method, TransactionStatus status) {
		return new TransactionItem(UUID.randomUUID(), type, method, 80_000, status, CREATED_AT);
	}
}
