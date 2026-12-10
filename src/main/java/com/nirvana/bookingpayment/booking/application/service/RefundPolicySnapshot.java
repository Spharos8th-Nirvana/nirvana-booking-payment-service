package com.nirvana.bookingpayment.booking.application.service;

import java.util.List;

import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.RefundPolicy;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

// 환불 규정 JSON(refundPolicySnapshot)을 읽고 쓴다. 상세 안내·이용자 취소가 읽고, 사본 갱신이 같은 형식으로 쓴다. (BK-11, BK-13, BK-32)
final class RefundPolicySnapshot {

	private static final TypeReference<List<RefundRule>> REFUND_RULES = new TypeReference<>() {
	};

	private RefundPolicySnapshot() {
	}

	// 예약 때 저장한 규정을 읽는다. 사찰 서비스는 부르지 않는다.
	static RefundPolicy read(JsonMapper jsonMapper, Booking booking) {
		return new RefundPolicy(jsonMapper.readValue(booking.getRefundPolicySnapshot(), REFUND_RULES));
	}

	// 규정 구간을 read가 읽는 JSON 배열로 바꾼다. 환불 규정 사본(policyReferences.rules)에 쓴다. (통합본 27번)
	static String write(JsonMapper jsonMapper, List<RefundRule> rules) {
		return jsonMapper.writeValueAsString(rules);
	}
}
