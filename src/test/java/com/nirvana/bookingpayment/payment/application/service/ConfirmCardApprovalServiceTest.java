package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.application.service.StartCardApprovalService.StartResult;
import com.nirvana.bookingpayment.payment.domain.TransactionStatus;

class ConfirmCardApprovalServiceTest {

	private final UUID paymentUuid = UUID.randomUUID();
	private final UUID userUuid = UUID.randomUUID();
	private final String orderId = paymentUuid.toString();
	private final StartCardApprovalService approvalStart = mock(StartCardApprovalService.class);
	private final ConfirmCardPaymentPort gateway = mock(ConfirmCardPaymentPort.class);
	private final ConfirmCardApprovalService service = new ConfirmCardApprovalService(approvalStart, gateway);

	@Test
	void returnsVerifiedGatewayEvidenceForAClaimedApproval() {
		when(approvalStart.start(paymentUuid, userUuid, "payment-key", orderId, 12500))
			.thenReturn(new StartResult(true, TransactionStatus.UNKNOWN));
		var approval = new CardApproval("payment-key", orderId, 12500, OffsetDateTime.parse("2026-12-04T10:00:00+09:00"));
		when(gateway.confirm("payment-key", orderId, 12500)).thenReturn(approval);

		var result = confirm();

		assertThat(result.storedStatus()).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(result.verifiedApproval()).contains(approval);
	}

	@Test
	void returnsStoredStatusForReplayWithoutCallingGateway() {
		when(approvalStart.start(paymentUuid, userUuid, "payment-key", orderId, 12500))
			.thenReturn(new StartResult(false, TransactionStatus.SUCCEEDED));

		var result = confirm();

		assertThat(result.storedStatus()).isEqualTo(TransactionStatus.SUCCEEDED);
		assertThat(result.verifiedApproval()).isEmpty();
		verifyNoInteractions(gateway);
	}

	@Test
	void leavesThePersistedClaimUnknownOnGatewayTimeout() {
		when(approvalStart.start(paymentUuid, userUuid, "payment-key", orderId, 12500))
			.thenReturn(new StartResult(true, TransactionStatus.UNKNOWN));
		when(gateway.confirm("payment-key", orderId, 12500)).thenThrow(new ResourceAccessException("timeout"));

		var result = confirm();

		assertThat(result.storedStatus()).isEqualTo(TransactionStatus.UNKNOWN);
		assertThat(result.verifiedApproval()).isEmpty();
	}

	private ConfirmCardApprovalService.ApprovalResult confirm() {
		return service.confirm(paymentUuid, userUuid, "payment-key", orderId, 12500);
	}
}
