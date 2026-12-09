package com.nirvana.bookingpayment.booking.application.port.out;

import java.util.UUID;

// 받은 이벤트를 processedEvents에 기록해 같은 이벤트를 두 번 처리하지 않게 한다. (K-14)
public interface ProcessedEventPort {

	// 처음 받은 eventId면 기록하고 true, 이미 처리한 eventId면 false다. 업무 변경과 같은 트랜잭션에서 부른다.
	boolean markProcessed(UUID eventId, String eventType);
}
