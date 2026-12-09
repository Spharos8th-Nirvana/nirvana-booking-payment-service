package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.nirvana.bookingpayment.booking.application.port.out.SeatHoldPort;

// Redis 좌석 되돌리기·키 지우기가 커밋 뒤에만 불리는지 확인한다. (BK-07, BK-48)
class SeatHoldReleaserTest {

	private static final UUID SCHEDULE_UUID = UUID.randomUUID();

	private final SeatHoldPort seatHoldPort = mock(SeatHoldPort.class);
	private final SeatHoldReleaser releaser = new SeatHoldReleaser(seatHoldPort);
	private final TransactionTemplate transactions = new TransactionTemplate(new NoOpTransactionManager());

	@Test
	void 커밋되면_커밋_뒤에_되돌린다() {
		transactions.executeWithoutResult(status -> {
			releaser.releaseAfterCommit(SCHEDULE_UUID, 2);
			verifyNoInteractions(seatHoldPort);
		});

		verify(seatHoldPort).release(SCHEDULE_UUID, 2);
	}

	@Test
	void 롤백되면_되돌리지_않는다() {
		assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
			releaser.releaseAfterCommit(SCHEDULE_UUID, 2);
			throw new IllegalStateException("rollback");
		})).isInstanceOf(IllegalStateException.class);

		verifyNoInteractions(seatHoldPort);
	}

	@Test
	void 트랜잭션이_없으면_바로_되돌린다() {
		releaser.releaseAfterCommit(SCHEDULE_UUID, 2);

		verify(seatHoldPort).release(SCHEDULE_UUID, 2);
	}

	@Test
	void 커밋되면_커밋_뒤에_남은_좌석_키를_지운다() {
		transactions.executeWithoutResult(status -> {
			releaser.evictAfterCommit(SCHEDULE_UUID);
			verifyNoInteractions(seatHoldPort);
		});

		verify(seatHoldPort).evictRemainingSeats(SCHEDULE_UUID);
	}

	@Test
	void 롤백되면_남은_좌석_키를_지우지_않는다() {
		assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
			releaser.evictAfterCommit(SCHEDULE_UUID);
			throw new IllegalStateException("rollback");
		})).isInstanceOf(IllegalStateException.class);

		verifyNoInteractions(seatHoldPort);
	}

	// 커밋·롤백 동기화 콜백만 실제처럼 부르는 트랜잭션 매니저.
	private static final class NoOpTransactionManager extends AbstractPlatformTransactionManager {

		@Override
		protected Object doGetTransaction() {
			return new Object();
		}

		@Override
		protected void doBegin(Object transaction, TransactionDefinition definition) {
		}

		@Override
		protected void doCommit(DefaultTransactionStatus status) {
		}

		@Override
		protected void doRollback(DefaultTransactionStatus status) {
		}
	}
}
