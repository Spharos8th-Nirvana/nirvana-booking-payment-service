package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingTermsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingTermsPort;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;

import lombok.RequiredArgsConstructor;

// 약관 Port를 JPA로 구현한다.
@Component
@RequiredArgsConstructor
public class BookingTermsPersistenceAdapter implements LoadBookingTermsPort, SaveBookingTermsPort {

	private final BookingTermsJpaRepository bookingTermsJpaRepository;
	private final BookingTermsMapper bookingTermsMapper;

	@Override
	public List<BookingTerms> listActiveForProgram(UUID programUuid) {
		return bookingTermsJpaRepository.findActiveForProgram(programUuid).stream()
			.map(bookingTermsMapper::toDomain)
			.toList();
	}

	@Override
	public Optional<BookingTerms> findByUuid(UUID bookingTermsUuid) {
		return bookingTermsJpaRepository.findByUuid(bookingTermsUuid).map(bookingTermsMapper::toDomain);
	}

	// 머지 저장이라 반환 Entity의 createdAt은 비어 있을 수 있다. 도메인에는 옮기지 않는다.
	@Override
	public BookingTerms save(BookingTerms terms) {
		BookingTermsJpaEntity saved = bookingTermsJpaRepository.save(bookingTermsMapper.toJpaEntity(terms));
		return bookingTermsMapper.toDomain(saved);
	}
}
