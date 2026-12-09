package com.nirvana.bookingpayment.booking.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.SyncTempleGateUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

import lombok.RequiredArgsConstructor;

// TempleUpserted를 사찰 게이트 사본에 반영한다. 이벤트 기록과 사본 변경을 한 트랜잭션으로 묶는다. (K-14, K-17)
@Service
@RequiredArgsConstructor
class SyncTempleGateService implements SyncTempleGateUseCase {

	private final ProcessedEventPort processedEvents;
	private final LoadSaleReferencePort loadReferences;
	private final SaveSaleReferencePort saveReferences;

	@Override
	@Transactional
	public void sync(Command command) {
		if (!processedEvents.markProcessed(command.eventId(), TEMPLE_UPSERTED)) {
			return;
		}
		var received = toGate(command);
		var saved = loadReferences.findTempleGate(command.templeUuid());
		if (saved.isPresent() && !saved.get().isOlderThan(received)) {
			return;
		}
		saveReferences.saveTempleGate(received);
	}

	private static TempleGate toGate(Command command) {
		return TempleGate.builder()
			.templeUuid(command.templeUuid())
			.templeName(command.templeName())
			.status(command.status())
			.statusChanging(command.statusChanging())
			.maxConcurrentCapacity(command.maxConcurrentCapacity())
			.sourceVersion(command.sourceVersion())
			.updatedAt(command.occurredAt())
			.build();
	}
}
