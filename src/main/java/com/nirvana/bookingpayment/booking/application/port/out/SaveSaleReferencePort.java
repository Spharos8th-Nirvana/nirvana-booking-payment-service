package com.nirvana.bookingpayment.booking.application.port.out;

import com.nirvana.bookingpayment.booking.domain.model.PolicyReference;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReference;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;

// Program·Temple 이벤트로 받은 판매 사본을 저장하는 포트. (K-17)
public interface SaveSaleReferencePort {

	// 프로그램 사본을 저장한다. 없으면 추가하고, 있으면 모든 컬럼을 덮어쓴다.
	void saveProgramReference(ProgramReference reference);

	// 사찰 게이트 사본을 저장한다. 없으면 추가하고, 있으면 모든 컬럼을 덮어쓴다.
	void saveTempleGate(TempleGate gate);

	// 환불 규정 사본을 저장한다. 없으면 추가하고, 있으면 모든 컬럼을 덮어쓴다. (BK-32, 통합본 27번)
	void savePolicyReference(PolicyReference reference);
}
