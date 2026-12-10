package com.nirvana.bookingpayment.payment.application.port.out;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Search;
import com.nirvana.bookingpayment.payment.application.port.in.ListAdminPaymentsUseCase.Transaction;

public interface AdminPaymentListPort {
	Page<Transaction> find(Search search, UUID matchedBookingUuid, Pageable pageable);
}
