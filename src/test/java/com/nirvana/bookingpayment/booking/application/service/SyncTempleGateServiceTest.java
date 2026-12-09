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

import com.nirvana.bookingpayment.booking.application.port.in.SyncTempleGateUseCase.Command;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;

// 사찰 게이트 사본의 중복 무시·없으면 생성·sourceVersion 비교를 확인한다. (K-14, K-17)
@ExtendWith(MockitoExtension.class)
class SyncTempleGateServiceTest {

	private static final UUID EVENT_ID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 12, 8, 3, 0);

	@Mock
	private ProcessedEventPort processedEvents;
	@Mock
	private LoadSaleReferencePort loadReferences;
	@Mock
	private SaveSaleReferencePort saveReferences;
	@InjectMocks
	private SyncTempleGateService service;

	@Test
	void 사본이_없으면_받은_상태와_발생_시각으로_만든다() {
		given(processedEvents.markProcessed(EVENT_ID, "TempleUpserted")).willReturn(true);
		given(loadReferences.findTempleGate(TEMPLE_UUID)).willReturn(Optional.empty());

		service.sync(command(1L));

		var saved = ArgumentCaptor.forClass(TempleGate.class);
		verify(saveReferences).saveTempleGate(saved.capture());
		assertThat(saved.getValue())
			.extracting(TempleGate::getTempleUuid, TempleGate::getTempleName, TempleGate::getStatus,
				TempleGate::isStatusChanging, TempleGate::getSourceVersion, TempleGate::getUpdatedAt)
			.containsExactly(TEMPLE_UUID, "봉은사", TempleGateStatus.INACTIVE, true, 1L, OCCURRED_AT);
	}

	@Test
	void 받은_sourceVersion이_더_크면_덮어쓴다() {
		given(processedEvents.markProcessed(EVENT_ID, "TempleUpserted")).willReturn(true);
		given(loadReferences.findTempleGate(TEMPLE_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(4L));

		verify(saveReferences).saveTempleGate(any());
	}

	@Test
	void 받은_sourceVersion이_같거나_작으면_무시한다() {
		given(processedEvents.markProcessed(EVENT_ID, "TempleUpserted")).willReturn(true);
		given(loadReferences.findTempleGate(TEMPLE_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(2L));

		verify(saveReferences, never()).saveTempleGate(any());
	}

	@Test
	void 이미_처리한_이벤트는_사본을_보지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "TempleUpserted")).willReturn(false);

		service.sync(command(9L));

		verifyNoInteractions(loadReferences, saveReferences);
	}

	private static Command command(long sourceVersion) {
		return new Command(EVENT_ID, TEMPLE_UUID, "봉은사", TempleGateStatus.INACTIVE, true, 30, sourceVersion,
			OCCURRED_AT);
	}

	private static TempleGate saved(long sourceVersion) {
		return TempleGate.builder().templeUuid(TEMPLE_UUID).sourceVersion(sourceVersion).build();
	}
}
