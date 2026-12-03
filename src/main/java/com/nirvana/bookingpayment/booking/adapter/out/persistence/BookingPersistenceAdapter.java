package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingPort;
import com.nirvana.bookingpayment.booking.domain.model.Booking;

import lombok.RequiredArgsConstructor;

// 예약 저장 포트를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class BookingPersistenceAdapter implements SaveBookingPort {

	private final BookingJpaRepository bookingJpaRepository;
	private final BookingMapper bookingMapper;

	@Override
	public Booking save(Booking booking) {
		return bookingMapper.toDomain(bookingJpaRepository.save(bookingMapper.toJpaEntity(booking)));
	}
}
