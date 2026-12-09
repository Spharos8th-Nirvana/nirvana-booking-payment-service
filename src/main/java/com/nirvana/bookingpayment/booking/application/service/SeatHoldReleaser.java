package com.nirvana.bookingpayment.booking.application.service;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;

import lombok.RequiredArgsConstructor;

// DB 좌석 변경을 커밋 뒤 Redis 남은 좌석에도 반영한다. 좌석 반환(만료·취소)과 정원 증가에서 쓴다. (BK-07, BK-48)
@Component
@RequiredArgsConstructor
public class SeatHoldReleaser {

	private final SeatHoldPort seatHoldPort;

	// 트랜잭션이 커밋된 뒤 Redis 남은 좌석에 인원만큼 더한다. 롤백되면 더하지 않고, 트랜잭션이 없으면 바로 더한다.
	public void releaseAfterCommit(UUID scheduleUuid, int headcount) {
		runAfterCommit(() -> seatHoldPort.release(scheduleUuid, headcount));
	}

	// 트랜잭션이 커밋된 뒤 Redis 남은 좌석 키를 지운다. 늘어난 정원이 다음 신청에서 DB 값으로 다시 채워진다.
	public void evictAfterCommit(UUID scheduleUuid) {
		runAfterCommit(() -> seatHoldPort.evictRemainingSeats(scheduleUuid));
	}

	// 롤백되면 실행하지 않고, 트랜잭션이 없으면 바로 실행한다.
	private void runAfterCommit(Runnable action) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			action.run();
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				action.run();
			}
		});
	}
}
