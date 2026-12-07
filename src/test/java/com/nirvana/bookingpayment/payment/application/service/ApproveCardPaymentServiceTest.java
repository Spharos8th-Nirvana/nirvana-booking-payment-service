package com.nirvana.bookingpayment.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import com.nirvana.bookingpayment.payment.application.port.in.ApproveCardPaymentUseCase.Command;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApproval;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmCardPaymentPort.CardApprovalRejectedException;
import com.nirvana.bookingpayment.payment.application.service.StartCardApprovalService.StartResult;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

// 토스 호출 결과를 성공·거절·결과 모름으로 나눠 tx2에 넘기는지만 본다. DB 동작은 CardApprovalTransactionTest에서 본다.
class ApproveCardPaymentServiceTest {

	private final UUID paymentUuid = UUID.randomUUID();
	private final UUID userUuid = UUID.randomUUID();
	private final String orderId = paymentUuid.toString();
	private final Command command = new Command(paymentUuid, userUuid, "payment-key", orderId, 12500);
	private final StartCardApprovalService approvalStart = mock(StartCardApprovalService.class);
	private final FinishCardApprovalService approvalFinish = mock(FinishCardApprovalService.class);
	private final ConfirmCardPaymentPort gateway = mock(ConfirmCardPaymentPort.class);
	private final ApproveCardPaymentService service = new ApproveCardPaymentService(approvalStart, approvalFinish,
		gateway);

	@Test
	void 토스가_승인하면_승인_결과를_tx2에_넘긴다() {
		claimed();
		var approval = new CardApproval("payment-key", orderId, 12500,
			OffsetDateTime.parse("2026-12-05T10:00:00+09:00"));
		when(gateway.confirm("payment-key", orderId, 12500)).thenReturn(approval);
		when(approvalFinish.succeed(paymentUuid, approval)).thenReturn(TransactionStatus.SUCCEEDED);

		assertThat(service.approve(command).status()).isEqualTo(TransactionStatus.SUCCEEDED);
	}

	@Test
	void 토스가_거절하면_실패로_기록한다() {
		claimed();
		when(gateway.confirm("payment-key", orderId, 12500))
			.thenThrow(new CardApprovalRejectedException("REJECT_CARD_COMPANY"));
		when(approvalFinish.fail(paymentUuid, "REJECT_CARD_COMPANY")).thenReturn(TransactionStatus.FAILED);

		assertThat(service.approve(command).status()).isEqualTo(TransactionStatus.FAILED);
	}

	@Test
	void 응답을_못_받으면_결과_모름으로_기록한다() {
		claimed();
		when(gateway.confirm("payment-key", orderId, 12500)).thenThrow(new ResourceAccessException("timeout"));
		when(approvalFinish.markUnknown(paymentUuid)).thenReturn(TransactionStatus.UNKNOWN);

		assertThat(service.approve(command).status()).isEqualTo(TransactionStatus.UNKNOWN);
		verify(approvalFinish).markUnknown(paymentUuid);
	}

	@Test
	void 이미_승인을_시작한_요청이면_토스를_다시_부르지_않는다() {
		when(approvalStart.start(paymentUuid, userUuid, "payment-key", orderId, 12500))
			.thenReturn(new StartResult(false, TransactionStatus.APPROVING));

		assertThat(service.approve(command).status()).isEqualTo(TransactionStatus.APPROVING);
		verifyNoInteractions(gateway, approvalFinish);
	}

	private void claimed() {
		when(approvalStart.start(paymentUuid, userUuid, "payment-key", orderId, 12500))
			.thenReturn(new StartResult(true, TransactionStatus.APPROVING));
	}
}
