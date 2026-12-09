package com.nirvana.bookingpayment.payment.adapter.out.persistence.entity;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.bookingpayment.global.entity.BaseTimeEntity;
import com.nirvana.bookingpayment.payment.domain.enums.PaymentMethod;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionStatus;
import com.nirvana.bookingpayment.payment.domain.enums.TransactionType;
import com.nirvana.bookingpayment.payment.domain.PaymentTransaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(catalog = "nirvana_payment", name = "paymentTransactions")
public class PaymentTransactionJpaEntity extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String uuid;

    @Column(nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String bookingUuid;

    @Column(nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String userUuid;

    @Column(nullable = false, length = 100)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType transactionType;

    @Column(nullable = false)
    private int amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status;

    @Column(nullable = false, length = 30)
    private String pgProvider;

    @Column(length = 64)
    private String orderId;

    @Column(length = 200)
    private String paymentKey;

    @Column(length = 64)
    private String transactionKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentMethod method;

    @Column(length = 100)
    private String failureCode;

    private LocalDateTime expiresAt;

    private LocalDateTime approvedAt;
    private LocalDateTime cancelRequestedAt;
    private LocalDateTime approvalRecoveryAfter;

    @Column(nullable = false)
    private boolean needsReview;

    @Column(length = 200)
    private String reviewReason;

    @Version
    private int version;

    protected PaymentTransactionJpaEntity() {
    }

    public PaymentTransactionJpaEntity(PaymentTransaction payment) {
        uuid = payment.uuid().toString();
        bookingUuid = payment.bookingUuid().toString();
        userUuid = payment.userUuid().toString();
        idempotencyKey = payment.idempotencyKey();
        transactionType = payment.transactionType();
        amount = payment.amount();
        status = payment.status();
        pgProvider = "TOSS_PAYMENTS";
        orderId = payment.orderId();
        method = payment.method();
        expiresAt = payment.expiresAt();
    }

    public PaymentTransaction toDomain() {
        return new PaymentTransaction(UUID.fromString(uuid), UUID.fromString(bookingUuid), UUID.fromString(userUuid),
            idempotencyKey, transactionType, method, amount, status, orderId, expiresAt, approvedAt, getCreatedAt());
    }

    public Long getId() {
        return id;
    }

    public String getPaymentKey() {
        return paymentKey;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public int getVersion() {
        return version;
    }

    public void applyRecoveredApproval(TransactionStatus outcome, String verifiedPaymentKey, LocalDateTime approvedAt) {
        status = outcome;
        paymentKey = verifiedPaymentKey;
        this.approvedAt = approvedAt;
        failureCode = outcome == TransactionStatus.FAILED ? "TOSS_APPROVAL_ABORTED" : null;
        approvalRecoveryAfter = null;
    }

    public boolean isCancellationRequested() {
        return cancelRequestedAt != null;
    }

    public void closeUnfundedDeposit(TransactionStatus outcome) {
        status = outcome;
    }

    public void completeDeposit(LocalDateTime approvedAt) {
        status = TransactionStatus.SUCCEEDED;
        this.approvedAt = approvedAt;
    }

    public boolean markForReview(String reason) {
        if (needsReview && reason.equals(reviewReason)) {
            return false;
        }
        needsReview = true;
        reviewReason = reason;
        return true;
    }

    public void finishRefund(TransactionStatus outcome, String cancellationKey, String failureCode) {
        if (transactionType == TransactionType.REFUND && status == TransactionStatus.SUCCEEDED) {
            return;
        }
        if (transactionType != TransactionType.REFUND || status != TransactionStatus.PROCESSING) {
            throw new IllegalStateException("Refund is not processing");
        }
        status = outcome;
        transactionKey = cancellationKey;
        this.failureCode = failureCode;
    }

    public void requestRefundWithAccount() {
        if (transactionType != TransactionType.REFUND || status != TransactionStatus.WAITING_ACCOUNT) {
            throw new IllegalStateException("Refund is not waiting for an account");
        }
        status = TransactionStatus.REQUESTED;
        failureCode = null;
    }
}
