package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDateTime;
import java.util.UUID;

// 만료 배치 대상 예약. (expiresAt, id)는 다음 묶음을 이어 읽는 커서로도 쓴다. (BK-42)
public record OverdueBooking(Long id, UUID uuid, LocalDateTime expiresAt) {
}
