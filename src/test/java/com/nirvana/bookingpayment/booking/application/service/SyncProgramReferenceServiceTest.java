package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.nirvana.bookingpayment.booking.application.port.in.SyncProgramReferenceUseCase.Command;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;

// 프로그램 사본의 중복 무시·없으면 생성·sourceVersion 비교를 확인한다. (K-14, K-17)
@ExtendWith(MockitoExtension.class)
class SyncProgramReferenceServiceTest {

	private static final UUID EVENT_ID = UUID.randomUUID();
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 12, 8, 3, 0);

	@Mock
	private ProcessedEventPort processedEvents;
	@Mock
	private LoadSaleReferencePort loadReferences;
	@Mock
	private SaveSaleReferencePort saveReferences;
	@InjectMocks
	private SyncProgramReferenceService service;

	@Test
	void 사본이_없으면_받은_값과_발생_시각으로_만든다() {
		given(processedEvents.markProcessed(EVENT_ID, "ProgramUpserted")).willReturn(true);
		given(loadReferences.findProgramReference(PROGRAM_UUID)).willReturn(Optional.empty());

		service.sync(command(1L));

		var saved = ArgumentCaptor.forClass(ProgramReference.class);
		verify(saveReferences).saveProgramReference(saved.capture());
		assertThat(saved.getValue())
			.extracting(ProgramReference::getProgramUuid, ProgramReference::getName, ProgramReference::getAdultPrice,
				ProgramReference::isAdminSuspended, ProgramReference::getSourceVersion, ProgramReference::getUpdatedAt)
			.containsExactly(PROGRAM_UUID, "산사의 하루", 80_000, true, 1L, OCCURRED_AT);
	}

	@Test
	void 받은_sourceVersion이_더_크면_덮어쓴다() {
		given(processedEvents.markProcessed(EVENT_ID, "ProgramUpserted")).willReturn(true);
		given(loadReferences.findProgramReference(PROGRAM_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(4L));

		verify(saveReferences).saveProgramReference(any());
	}

	@Test
	void 받은_sourceVersion이_같거나_작으면_무시한다() {
		given(processedEvents.markProcessed(EVENT_ID, "ProgramUpserted")).willReturn(true);
		given(loadReferences.findProgramReference(PROGRAM_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(3L));

		verify(saveReferences, never()).saveProgramReference(any());
	}

	@Test
	void 이미_처리한_이벤트는_사본을_보지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "ProgramUpserted")).willReturn(false);

		service.sync(command(9L));

		verifyNoInteractions(loadReferences, saveReferences);
	}

	private static Command command(long sourceVersion) {
		return new Command(EVENT_ID, PROGRAM_UUID, UUID.randomUUID(), "봉은사", "산사의 하루",
			ProgramReferenceCategory.TEMPLE_FOOD, 80_000, 50_000, ProgramReferenceStatus.ACTIVE, true, sourceVersion,
			OCCURRED_AT);
	}

	private static ProgramReference saved(long sourceVersion) {
		return ProgramReference.builder().programUuid(PROGRAM_UUID).sourceVersion(sourceVersion).build();
	}
}
