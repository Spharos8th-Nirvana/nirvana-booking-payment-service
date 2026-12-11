package com.nirvana.bookingpayment.booking.application.port.out;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.nirvana.bookingpayment.booking.application.port.in.AdminBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;

// 예약 조회 포트.
public interface LoadBookingPort {

	// 단건 조회: 같은 사용자의 같은 멱등키로 만든 예약을 찾는다. 예약 신청 재요청에서 쓴다. (BK-07)
	Optional<Booking> findByIdempotencyKey(UUID userUuid, String idempotencyKey);

	// 단건 조회: 본인 예약을 UUID로 찾는다. 남의 예약은 없는 것과 같다. 예약 결과·상세 조회에서 쓴다. (BK-09, BK-11)
	Optional<Booking> findOwnedBooking(UUID bookingUuid, UUID userUuid);

	// 다건 조회: 본인 예약을 최신 신청순으로 한 페이지 읽는다. status가 null이면 전체다. 내 예약 내역에서 쓴다. (BK-10)
	Page<Booking> listOwnedBookings(UUID userUuid, BookingStatus status, Pageable pageable);

	// 다건 조회: 조건에 맞는 전체 예약을 최신 신청순으로 한 페이지 읽는다. 관리자 예약 목록에서 쓴다. (BK-31)
	Page<Booking> searchBookings(AdminBookingSearchCondition condition, Pageable pageable);

	// 다건 조회: 한 사찰의 예약을 조건으로 걸러 최신 신청순으로 한 페이지 읽는다. 운영자 예약 목록에서 쓴다. (BK-21, BK-23)
	Page<Booking> searchTempleBookings(OperatorBookingSearchCondition condition, Pageable pageable);

	// 다건 조회: 여러 예약의 취소 이력을 한 번에 읽는다. 운영자 취소 목록의 취소 주체·사유에서 쓴다. (BK-23)
	List<BookingStatusHistory> listCancelHistories(Collection<Long> bookingIds);

	// 다건 조회: 예약의 참가자를 입력 순서대로 읽는다. 예약 상세에서 쓴다. (BK-11)
	List<BookingParticipant> listParticipants(Long bookingId);

	// 다건 조회: 회차의 확정 예약을 신청 순(createdAt, id)으로 읽는다. 운영자 회차 명단에서 쓴다. (BK-24)
	List<Booking> listConfirmedBookingsInSchedule(UUID scheduleUuid);

	// 다건 조회: 여러 예약의 참가자를 대표 먼저, 입력 순서로 한 번에 읽는다. 운영자 회차 명단에서 쓴다. (BK-24)
	List<BookingParticipant> listParticipantsOfBookings(Collection<Long> bookingIds);

	// 다건 조회: 예약의 상태 이력을 오래된 순으로 읽는다. 예약 상세에서 쓴다. (BK-11, BK-45)
	List<BookingStatusHistory> listStatusHistories(Long bookingId);

	// 다건 조회: 종료일(한국 날짜)이 기준일 이하인 확정 예약 UUID를 읽는다. 자동 이용완료 배치에서 쓴다. (BK-43)
	// 종료일은 endDate이고, 없으면 startDate다.
	List<UUID> listConfirmedBookingUuidsEndedOnOrBefore(LocalDate endDate);

	// 단건 조회: 예약을 UUID로 잠그지 않고 읽는다. 운영자 이용완료·노쇼에서 사찰 권한을 먼저 확인할 때 쓴다. (BK-27, BK-28)
	Optional<Booking> findBooking(UUID bookingUuid);

	// 단건 조회: 회차 종료일(한국 날짜)을 읽는다. endDate가 없으면 startDate다. 운영자 이용완료에서 쓴다. (BK-27)
	Optional<LocalDate> findScheduleEndDate(UUID scheduleUuid);

	// 단건 조회: 회차 시작일(한국 날짜)을 읽는다. 운영자 노쇼 처리에서 쓴다. (BK-28)
	Optional<LocalDate> findScheduleStartDate(UUID scheduleUuid);

	// 단건 조회: 예약 행을 잠그고 읽는다. 여러 서버가 같은 예약을 동시에 바꾸지 않게 한다. (BK-43)
	Optional<Booking> findLockedBooking(UUID bookingUuid);

	// 다건 조회: 기한이 기준 시각 이하인 결제대기 예약을 (기한, id)순으로 after 다음부터 최대 limit개 읽는다. after가 null이면 처음부터다. 만료 배치에서 쓴다. (BK-42)
	List<OverdueBooking> listOverduePendingBookings(LocalDateTime now, OverdueBooking after, int limit);

	// 단건 조회: 회차에 상태와 관계없이 예약이 있는지 본다. 예약 사용 확인에서 쓴다. (PRG-S-011)
	boolean existsBookingInSchedule(UUID scheduleUuid);

	// 단건 조회: 프로그램에 상태와 관계없이 예약이 있는지 본다. 예약 사용 확인에서 쓴다. (PRG-X-010)
	boolean existsBookingInProgram(UUID programUuid);

	// 단건 조회: 회차의 진행 중 예약(결제 대기·확정) 수를 센다. 예약 사용 확인에서 쓴다. (BK-47)
	long countOngoingBookingsInSchedule(UUID scheduleUuid);

	// 단건 조회: 프로그램의 진행 중 예약(결제 대기·확정) 수를 센다. 예약 사용 확인에서 쓴다. (PRG-X-010)
	long countOngoingBookingsInProgram(UUID programUuid);

	// 단건 조회: 사찰에 상태와 관계없이 예약이 있는지 본다. 예약 사용 확인에서 쓴다. (BK-51)
	boolean existsBookingInTemple(UUID templeUuid);

	// 단건 조회: 사찰의 진행 중 예약(결제 대기·확정) 수를 센다. 사찰 상태 전환 전 확인에서 쓴다. (BK-51, TEM-X-007)
	long countOngoingBookingsInTemple(UUID templeUuid);
}
