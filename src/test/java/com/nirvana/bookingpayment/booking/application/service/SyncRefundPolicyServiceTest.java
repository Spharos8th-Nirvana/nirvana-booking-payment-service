package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.booking.application.port.in.SyncRefundPolicyUseCase.Command;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

// 환불 규정 사본의 중복 무시·없으면 생성·versionNo 비교를 확인한다. (BK-32, K-14, K-17)
class SyncRefundPolicyServiceTest {

	private static final UUID EVENT_ID = UUID.randomUUID();
	private static final UUID TEMPLE_UUID = UUID.randomUUID();
	private static final UUID POLICY_SET_UUID = UUID.randomUUID();
	private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 12, 8, 3, 0);
	private static final List<RefundRule> RULES = List.of(new RefundRule(7, 100), new RefundRule(1, 50));
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final ProcessedEventPort processedEvents = mock(ProcessedEventPort.class);
	private final LoadSaleReferencePort loadReferences = mock(LoadSaleReferencePort.class);
	private final SaveSaleReferencePort saveReferences = mock(SaveSaleReferencePort.class);
	private final SyncRefundPolicyService service =
		new SyncRefundPolicyService(processedEvents, loadReferences, saveReferences, JSON);

	@Test
	void 사본이_없으면_받은_규정과_버전으로_만든다() {
		given(processedEvents.markProcessed(EVENT_ID, "CancellationPolicyActivated")).willReturn(true);
		given(loadReferences.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.empty());

		service.sync(command(3));

		var saved = ArgumentCaptor.forClass(PolicyReference.class);
		verify(saveReferences).savePolicyReference(saved.capture());
		assertThat(saved.getValue())
			.extracting(PolicyReference::getTempleUuid, PolicyReference::getPolicySetUuid,
				PolicyReference::getVersionNo, PolicyReference::getSourceVersion, PolicyReference::getUpdatedAt)
			.containsExactly(TEMPLE_UUID, POLICY_SET_UUID, 3, 3L, OCCURRED_AT);
		assertThat(JSON.readValue(saved.getValue().getRules(), new TypeReference<List<RefundRule>>() {
		})).isEqualTo(RULES);
	}

	@Test
	void 받은_versionNo가_더_크면_덮어쓴다() {
		given(processedEvents.markProcessed(EVENT_ID, "CancellationPolicyActivated")).willReturn(true);
		given(loadReferences.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(4));

		verify(saveReferences).savePolicyReference(any());
	}

	@Test
	void 받은_versionNo가_같으면_무시한다() {
		given(processedEvents.markProcessed(EVENT_ID, "CancellationPolicyActivated")).willReturn(true);
		given(loadReferences.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(3));

		verify(saveReferences, never()).savePolicyReference(any());
	}

	@Test
	void 받은_versionNo가_작으면_무시한다() {
		given(processedEvents.markProcessed(EVENT_ID, "CancellationPolicyActivated")).willReturn(true);
		given(loadReferences.findPolicyReference(TEMPLE_UUID)).willReturn(Optional.of(saved(3L)));

		service.sync(command(2));

		verify(saveReferences, never()).savePolicyReference(any());
	}

	@Test
	void 이미_처리한_이벤트는_사본을_보지_않는다() {
		given(processedEvents.markProcessed(EVENT_ID, "CancellationPolicyActivated")).willReturn(false);

		service.sync(command(9));

		verifyNoInteractions(loadReferences, saveReferences);
	}

	private static Command command(int versionNo) {
		return new Command(EVENT_ID, TEMPLE_UUID, POLICY_SET_UUID, versionNo, RULES, OCCURRED_AT);
	}

	private static PolicyReference saved(long sourceVersion) {
		return PolicyReference.builder().templeUuid(TEMPLE_UUID).sourceVersion(sourceVersion).build();
	}
}
