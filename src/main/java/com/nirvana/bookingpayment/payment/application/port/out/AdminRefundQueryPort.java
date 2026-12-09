package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.Refund;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.RefundPage;
import com.nirvana.bookingpayment.payment.application.port.in.AdminRefundQueryUseCase.Search;

public interface AdminRefundQueryPort {
	RefundPage findFailedOrUnknown(Search search);

	Optional<Refund> find(UUID refundUuid);
}
