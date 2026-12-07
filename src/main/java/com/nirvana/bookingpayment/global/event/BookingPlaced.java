package com.nirvana.bookingpayment.global.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BookingPlaced(UUID eventId, String eventType, Payload payload) {

	public static final String TYPE = "BookingPlaced";

	public record Payload(UUID bookingUuid, UUID userUuid, int amount,
		@JsonFormat(shape = JsonFormat.Shape.STRING) Instant expiresAt, String orderName) {
	}
}
