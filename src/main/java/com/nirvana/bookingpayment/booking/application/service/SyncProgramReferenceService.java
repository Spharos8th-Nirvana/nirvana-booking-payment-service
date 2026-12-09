package com.nirvana.bookingpayment.booking.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.SyncProgramReferenceUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;

import lombok.RequiredArgsConstructor;

// ProgramUpserted를 프로그램 사본에 반영한다. 이벤트 기록과 사본 변경을 한 트랜잭션으로 묶는다. (K-14, K-17)
@Service
@RequiredArgsConstructor
class SyncProgramReferenceService implements SyncProgramReferenceUseCase {

	private final ProcessedEventPort processedEvents;
	private final LoadSaleReferencePort loadReferences;
	private final SaveSaleReferencePort saveReferences;

	@Override
	@Transactional
	public void sync(Command command) {
		if (!processedEvents.markProcessed(command.eventId(), PROGRAM_UPSERTED)) {
			return;
		}
		var received = toReference(command);
		var saved = loadReferences.findProgramReference(command.programUuid());
		if (saved.isPresent() && !saved.get().isOlderThan(received)) {
			return;
		}
		saveReferences.saveProgramReference(received);
	}

	private static ProgramReference toReference(Command command) {
		return ProgramReference.builder()
			.programUuid(command.programUuid())
			.templeUuid(command.templeUuid())
			.templeName(command.templeName())
			.name(command.name())
			.category(command.category())
			.adultPrice(command.adultPrice())
			.youthPrice(command.youthPrice())
			.status(command.status())
			.adminSuspended(command.adminSuspended())
			.sourceVersion(command.sourceVersion())
			.updatedAt(command.occurredAt())
			.build();
	}
}
