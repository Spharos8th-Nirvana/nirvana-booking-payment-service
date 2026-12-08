package com.nirvana.bookingpayment.payment.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.payment.application.port.out.CardApprovalAttemptPort;
import com.nirvana.bookingpayment.payment.application.port.out.ConfirmVirtualAccountPort.IssuedAccount;
import com.nirvana.bookingpayment.payment.application.port.out.PaymentEventOutboxPort;
import com.nirvana.bookingpayment.payment.application.port.out.VirtualAccountPort;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountDetails;
import com.nirvana.bookingpayment.payment.domain.VirtualAccountIssued;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class FinishVirtualAccountIssuanceService {

	private final CardApprovalAttemptPort attempts;
	private final VirtualAccountPort accounts;
	private final PaymentEventOutboxPort outbox;
	private final VirtualAccountSecretEncryption encryption;
	private final Clock clock;

	@Transactional(transactionManager = "paymentTransactionManager", propagation = Propagation.REQUIRES_NEW)
	public TransactionStatus finish(UUID paymentUuid, IssuedAccount issued) {
		var payment = attempts.lock(paymentUuid).orElseThrow().payment();
		if (payment.status() != TransactionStatus.APPROVING) {
			return payment.status();
		}
		var now = LocalDateTime.now(clock);
		if (!validAccount(issued) || payment.expiresAt() == null
			|| !issued.dueDate().toInstant().equals(payment.expiresAt().toInstant(ZoneOffset.UTC))
			|| !now.isBefore(payment.expiresAt())) {
			attempts.finish(paymentUuid, new CardApprovalAttemptPort.Unknown());
			return TransactionStatus.UNKNOWN;
		}
		var details = new VirtualAccountDetails(issued.bankCode(), issued.accountNumber(), issued.holderName(),
			issued.dueDate().toInstant());
		String secret = encryption.encrypt(issued.secret());
		if (!attempts.finish(paymentUuid, new CardApprovalAttemptPort.WaitingDeposit())) {
			throw new IllegalStateException("Virtual account approval claim lost after locking payment");
		}
		accounts.save(paymentUuid, details, secret, now);
		outbox.appendVirtualAccountIssued(VirtualAccountIssued.of(payment, details.dueDate(), now));
		return TransactionStatus.WAITING_DEPOSIT;
	}

	private boolean validAccount(IssuedAccount account) {
		return account != null && account.dueDate() != null && fits(account.bankCode(), 10)
			&& fits(account.accountNumber(), 50) && fits(account.holderName(), 100) && fits(account.secret(), 50);
	}

	private boolean fits(String value, int maxLength) {
		return value != null && !value.isBlank() && value.length() <= maxLength;
	}
}
