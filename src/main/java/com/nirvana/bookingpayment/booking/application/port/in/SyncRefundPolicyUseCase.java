package com.nirvana.bookingpayment.booking.application.port.in;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.RefundRule;

// 사찰 환불 규정 변경 이벤트로 환불 규정 사본(policyReferences)을 갱신한다. (BK-32, 통합본 27번)
public interface SyncRefundPolicyUseCase {

	// 이벤트 이름은 아직 임시다. 확정되면 이 값만 바꾼다. (통합본 27번)
	String CANCELLATION_POLICY_ACTIVATED = "CancellationPolicyActivated";

	// 사본이 없으면 만들고, 받은 versionNo가 저장값보다 클 때만 덮어쓴다. (K-17)
	void sync(Command command);

	// occurredAt은 사본의 updatedAt으로 쓰는 이벤트 발생 시각(UTC)이다.
	record Command(UUID eventId, UUID templeUuid, UUID policySetUuid, int versionNo, List<RefundRule> rules,
		LocalDateTime occurredAt) {

		public Command {
			rules = List.copyOf(rules);
		}
	}
}
