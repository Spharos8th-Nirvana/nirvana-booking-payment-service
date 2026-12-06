package com.nirvana.bookingpayment.payment.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.payment.application.port.out.BookingPaymentTargetPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PaymentTargetProjectionAdapter implements BookingPaymentTargetPort {

	private static final String SELECT_TARGET = """
		SELECT bookingUuid, userUuid, amount, expiresAt, status, orderName
		FROM nirvana_payment.paymentTargets WHERE bookingUuid = ?
		""";

	private static final RowMapper<Target> TARGET_MAPPER = (row, index) -> new Target(
		UUID.fromString(row.getString("bookingUuid")), UUID.fromString(row.getString("userUuid")),
		row.getInt("amount"), row.getTimestamp("expiresAt").toLocalDateTime(),
		"OPEN".equals(row.getString("status")), row.getString("orderName"));

	private final JdbcTemplate jdbc;

	@Override
	public Optional<Target> findOwnedTarget(UUID bookingUuid, UUID userUuid) {
		return jdbc.query(SELECT_TARGET + " AND userUuid = ?", TARGET_MAPPER,
			bookingUuid.toString(), userUuid.toString()).stream().findFirst();
	}

	@Override
	public Optional<Target> lockTarget(UUID bookingUuid) {
		return jdbc.query(SELECT_TARGET + " FOR UPDATE", TARGET_MAPPER, bookingUuid.toString())
			.stream().findFirst();
	}
}
