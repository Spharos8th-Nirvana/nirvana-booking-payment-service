package com.nirvana.bookingpayment.booking.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListCurrentBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingTermsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingTermsPort;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 약관 조회·등록·수정 순서를 조립한다. 적용 중·수정 가능 판단은 도메인 BookingTerms가 한다. (BK-05, BK-33)
@Service
@RequiredArgsConstructor
public class BookingTermsService
	implements ListCurrentBookingTermsUseCase, CreateBookingTermsUseCase, UpdateBookingTermsUseCase {

	// 같은 코드면 프로그램 약관이 공통 약관보다 먼저, 그다음 적용 시작이 늦은(최신) 약관이 먼저다.
	private static final Comparator<BookingTerms> CURRENT_FIRST = Comparator
		.comparing(BookingTerms::isCommon)
		.thenComparing(BookingTerms::getEffectiveAt, Comparator.reverseOrder())
		.thenComparing(BookingTerms::getId, Comparator.reverseOrder());

	private final LoadBookingTermsPort loadBookingTermsPort;
	private final SaveBookingTermsPort saveBookingTermsPort;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public List<BookingTerms> listCurrentBookingTerms(UUID programUuid) {
		LocalDateTime now = LocalDateTime.now(clock);
		Map<BookingTermsCode, BookingTerms> currentByCode = new EnumMap<>(BookingTermsCode.class);
		loadBookingTermsPort.listActiveForProgram(programUuid).stream()
			.filter(terms -> terms.isInEffect(now))
			.sorted(CURRENT_FIRST)
			.forEach(terms -> currentByCode.putIfAbsent(terms.getCode(), terms));
		return List.copyOf(currentByCode.values());
	}

	@Override
	@Transactional
	public BookingTerms createBookingTerms(CreateBookingTermsCommand command) {
		BookingTerms terms = BookingTerms.create(command.programUuid(), command.code(), command.title(),
			command.content(), command.version(), command.required(), command.effectiveAt(), command.createdBy(),
			LocalDateTime.now(clock));
		return saveBookingTermsPort.save(terms);
	}

	@Override
	@Transactional
	public BookingTerms updateBookingTerms(UpdateBookingTermsCommand command) {
		BookingTerms terms = loadBookingTermsPort.findByUuid(command.bookingTermsUuid())
			.orElseThrow(() -> new BusinessException(ErrorCode.TERMS_NOT_FOUND));
		terms.update(command.code(), command.title(), command.content(), command.version(), command.required(),
			command.effectiveAt(), command.updatedBy(), LocalDateTime.now(clock));
		return saveBookingTermsPort.save(terms);
	}
}
