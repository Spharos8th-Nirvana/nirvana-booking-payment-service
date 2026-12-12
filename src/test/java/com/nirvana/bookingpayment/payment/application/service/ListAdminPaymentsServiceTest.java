package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.nirvana.bookingpayment.global.config.JpaAuditingConfig;
import com.nirvana.bookingpayment.global.config.SharedDataSourceConfig;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.entity.PaymentTransactionJpaEntity;
import com.nirvana.bookingpayment.payment.adapter.out.persistence.repository.PaymentTransactionJpaRepository;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Search;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Transaction;
import com.nirvana.bookingpayment.payment.application.port.out.AdminPaymentBookingNumbers;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop",
	includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern =
		"com\\.nirvana\\.bookingpayment\\.payment\\.adapter\\.out\\.persistence\\.AdminPaymentListPersistenceAdapter"))
@Import({JpaAuditingConfig.class, SharedDataSourceConfig.class, ListAdminPaymentsService.class})
class ListAdminPaymentsServiceTest {

	@Autowired
	private PaymentTransactionJpaRepository payments;

	@Autowired
	private ListAdminPaymentsService service;

	@MockitoBean
	private AdminPaymentBookingNumbers bookings;

	@Test
	void bookingNumberFindsPaymentAndRefundWithMatchingTotalAndFilters() {
		var bookingUuid = UUID.randomUUID();
		var payment = savePayment(bookingUuid);
		var refund = PaymentTransaction.requestRefund(payment, 1_000);
		payments.saveAndFlush(new PaymentTransactionJpaEntity(refund));
		savePayment(UUID.randomUUID());
		given(bookings.findUuid("BK-1")).willReturn(Optional.of(bookingUuid));
		given(bookings.findNumbers(List.of(bookingUuid))).willReturn(Map.of(bookingUuid, "BK-1"));

		var firstPage = service.list(new Search("BK-1", null, null, null, null), PageRequest.of(0, 1));
		assertThat(firstPage.getTotalElements()).isEqualTo(2);
		assertThat(firstPage.getContent()).extracting(Transaction::transactionUuid).containsExactly(refund.uuid());
		assertThat(firstPage.getContent().getFirst().bookingNumber()).isEqualTo("BK-1");

		var filtered = service.list(new Search("BK-1", TransactionType.PAYMENT, TransactionStatus.READY,
			PaymentMethod.CARD, null), PageRequest.of(0, 10));
		assertThat(filtered.getTotalElements()).isEqualTo(1);
		assertThat(filtered.getContent()).extracting(Transaction::transactionUuid).containsExactly(payment.uuid());
		assertThat(service.list(new Search("unmatched", null, null, null, null), PageRequest.of(0, 10))).isEmpty();
	}

	@Test
	void needsReviewFilterReturnsOnlyPaymentsMarkedForReviewWithTheirReason() {
		var bookingUuid = UUID.randomUUID();
		var reviewed = savePayment(bookingUuid);
		var normal = savePayment(bookingUuid);
		payments.findAll().stream()
			.filter(row -> row.toDomain().uuid().equals(reviewed.uuid()))
			.forEach(row -> {
				row.markForReview("TOSS_APPROVAL_RECOVERY_MISMATCH");
				payments.saveAndFlush(row);
			});
		given(bookings.findNumbers(List.of(bookingUuid))).willReturn(Map.of(bookingUuid, "BK-2"));

		var marked = service.list(new Search(null, null, null, null, true), PageRequest.of(0, 10));
		assertThat(marked.getContent()).singleElement().satisfies(row -> {
			assertThat(row.transactionUuid()).isEqualTo(reviewed.uuid());
			assertThat(row.needsReview()).isTrue();
			assertThat(row.reviewReason()).isEqualTo("TOSS_APPROVAL_RECOVERY_MISMATCH");
		});
		assertThat(service.list(new Search(null, null, null, null, false), PageRequest.of(0, 10)).getContent())
			.extracting(Transaction::transactionUuid).containsExactly(normal.uuid());
		assertThat(service.list(new Search(null, null, null, null, null), PageRequest.of(0, 10)).getTotalElements())
			.isEqualTo(2);
	}

	private PaymentTransaction savePayment(UUID bookingUuid) {
		var payment = PaymentTransaction.prepare(bookingUuid, UUID.randomUUID(), UUID.randomUUID().toString(),
			PaymentMethod.CARD, 12_500, LocalDateTime.of(2026, 12, 10, 12, 0));
		payments.saveAndFlush(new PaymentTransactionJpaEntity(payment));
		return payment;
	}
}
