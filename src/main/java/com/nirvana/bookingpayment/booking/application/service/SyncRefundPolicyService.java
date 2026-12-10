package com.nirvana.bookingpayment.booking.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.SyncRefundPolicyUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.ProcessedEventPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveSaleReferencePort;
import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

// 환불 규정 변경 이벤트를 사본에 반영한다. 이벤트 기록과 사본 변경을 한 트랜잭션으로 묶는다. (BK-32, K-14, K-17)
@Service
@RequiredArgsConstructor
class SyncRefundPolicyService implements SyncRefundPolicyUseCase {

	private final ProcessedEventPort processedEvents;
	private final LoadSaleReferencePort loadReferences;
	private final SaveSaleReferencePort saveReferences;
	private final JsonMapper jsonMapper;

	@Override
	@Transactional
	public void sync(Command command) {
		if (!processedEvents.markProcessed(command.eventId(), CANCELLATION_POLICY_ACTIVATED)) {
			return;
		}
		var received = toReference(command);
		var saved = loadReferences.findPolicyReference(command.templeUuid());
		if (saved.isPresent() && !saved.get().isOlderThan(received)) {
			return;
		}
		saveReferences.savePolicyReference(received);
	}

	// versionNo는 사찰마다 1씩 늘어나는 정책 버전이라 sourceVersion으로 그대로 쓴다.
	private PolicyReference toReference(Command command) {
		return PolicyReference.builder()
			.templeUuid(command.templeUuid())
			.policySetUuid(command.policySetUuid())
			.versionNo(command.versionNo())
			.rules(RefundPolicySnapshot.write(jsonMapper, command.rules()))
			.sourceVersion(command.versionNo())
			.updatedAt(command.occurredAt())
			.build();
	}
}
