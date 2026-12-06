package com.nirvana.bookingpayment.global.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

public record BookingPlaced(UUID eventId, String eventType,
	@JsonFormat(shape = JsonFormat.Shape.STRING) Instant occurredAt, UUID bookingUuid,
	UUID userUuid, int amount, @JsonFormat(shape = JsonFormat.Shape.STRING) Instant expiresAt, String orderName) {

	public static final String TYPE = "BookingPlaced";
}
