package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;

import lombok.RequiredArgsConstructor;

// processedEvents(eventId PK)에 INSERT하고, 키 중복이면 이미 처리한 이벤트로 본다. (K-14)
@Component
@RequiredArgsConstructor
class ProcessedEventPersistenceAdapter implements ProcessedEventPort {

	private final JdbcTemplate jdbc;

	@Override
	public boolean markProcessed(UUID eventId, String eventType) {
		try {
			jdbc.update("INSERT INTO processedEvents (eventId, eventType) VALUES (?, ?)", eventId.toString(), eventType);
			return true;
		} catch (DuplicateKeyException duplicate) {
			return false;
		}
	}
}
