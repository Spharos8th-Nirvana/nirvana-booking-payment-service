package com.nirvana.bookingpayment.booking.application.service;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;

import lombok.RequiredArgsConstructor;

// DB에서 돌려준 좌석을 커밋 뒤 Redis 남은 좌석에도 되돌린다. 만료·취소처럼 좌석을 반환하는 곳에서 쓴다. (BK-07)
@Component
@RequiredArgsConstructor
public class SeatHoldReleaser {

	private final SeatHoldPort seatHoldPort;

	// 트랜잭션이 커밋된 뒤 Redis 남은 좌석에 인원만큼 더한다. 롤백되면 더하지 않고, 트랜잭션이 없으면 바로 더한다.
	public void releaseAfterCommit(UUID scheduleUuid, int headcount) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			seatHoldPort.release(scheduleUuid, headcount);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				seatHoldPort.release(scheduleUuid, headcount);
			}
		});
	}
}
