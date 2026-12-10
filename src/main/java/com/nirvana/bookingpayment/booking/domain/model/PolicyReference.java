package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

// 사찰의 활성 취소·환불 규정 사본. 예약 신청 때 읽어 예약 행에 복사한다. (BK-06, BK-07, BK-32)
// rules는 예약의 refundPolicySnapshot으로 그대로 복사하므로 JSON 문자열로 둔다.
@Getter
public class PolicyReference {

	private final UUID templeUuid;
	private final UUID policySetUuid;
	private final int versionNo;
	private final String rules;
	private final long sourceVersion;
	private final LocalDateTime updatedAt;

	// 저장된 값으로 되살릴 때 쓴다.
	@Builder
	private PolicyReference(UUID templeUuid, UUID policySetUuid, int versionNo, String rules, long sourceVersion,
		LocalDateTime updatedAt) {
		this.templeUuid = templeUuid;
		this.policySetUuid = policySetUuid;
		this.versionNo = versionNo;
		this.rules = rules;
		this.sourceVersion = sourceVersion;
		this.updatedAt = updatedAt;
	}

	// 받은 사본의 sourceVersion이 저장값보다 클 때만 true다. 늦게 온 옛 버전으로 덮어쓰지 않는다. (BK-32, 통합본 27번)
	public boolean isOlderThan(PolicyReference received) {
		return sourceVersion < received.sourceVersion;
	}
}
