package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

// 예약 신청 때 읽는 사찰·가격·환불 규정 사본 조회 포트. (BK-07)
public interface LoadSaleReferencePort {

	// 단건 조회: 사찰 판매 게이트를 찾는다. 예약 신청에서 쓴다.
	Optional<TempleGate> findTempleGate(UUID templeUuid);

	// 단건 조회: 프로그램 가격 사본을 찾는다. 예약 신청에서 쓴다.
	Optional<ProgramReference> findProgramReference(UUID programUuid);

	// 단건 조회: 사찰의 활성 환불 규정 사본을 찾는다. 예약 신청에서 쓴다.
	Optional<PolicyReference> findPolicyReference(UUID templeUuid);
}
