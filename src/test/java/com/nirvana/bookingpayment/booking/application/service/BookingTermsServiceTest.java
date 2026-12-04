package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingTermsPort;
import com.nirvana.bookingpayment.booking.application.port.out.SaveBookingTermsPort;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 고정 Clock으로 적용 중 판단과 등록·수정 순서를 확인한다. DB 없이 돈다.
class BookingTermsServiceTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 1, 0, 0);
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
	private static final UUID PROGRAM_UUID = UUID.randomUUID();
	private static final UUID ADMIN_UUID = UUID.randomUUID();

	private LoadBookingTermsPort loadPort;
	private SaveBookingTermsPort savePort;
	private BookingTermsService service;

	@BeforeEach
	void setUp() {
		loadPort = mock(LoadBookingTermsPort.class);
		savePort = mock(SaveBookingTermsPort.class);
		service = new BookingTermsService(loadPort, savePort, FIXED_CLOCK);
	}

	@Test
	void 적용_중인_약관만_보이고_적용_예정과_초안은_빠진다() {
		BookingTerms inEffect = terms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.minusDays(1));
		BookingTerms startsNow = terms(2L, null, BookingTermsCode.PRIVACY_OPTIONAL, NOW);
		BookingTerms scheduled = terms(3L, null, BookingTermsCode.THIRD_PARTY_PROVISION, NOW.plusSeconds(1));
		BookingTerms draft = terms(4L, null, BookingTermsCode.THIRD_PARTY_PROVISION, null);
		given(loadPort.listActiveForProgram(null)).willReturn(List.of(inEffect, startsNow, scheduled, draft));

		List<BookingTerms> result = service.listCurrentBookingTerms(null);

		assertThat(result).containsExactly(inEffect, startsNow);
	}

	@Test
	void 같은_코드면_적용_시작이_가장_늦은_버전만_보인다() {
		BookingTerms oldVersion = terms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.minusDays(30));
		BookingTerms latestVersion = terms(2L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.minusDays(1));
		BookingTerms scheduledVersion = terms(3L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.plusDays(1));
		given(loadPort.listActiveForProgram(null)).willReturn(List.of(oldVersion, latestVersion, scheduledVersion));

		List<BookingTerms> result = service.listCurrentBookingTerms(null);

		assertThat(result).containsExactly(latestVersion);
	}

	@Test
	void 같은_코드에_프로그램_약관이_있으면_공통_약관_대신_보인다() {
		BookingTerms commonPrivacy = terms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.minusDays(1));
		BookingTerms programPrivacy = terms(2L, PROGRAM_UUID, BookingTermsCode.PRIVACY_REQUIRED, NOW.minusDays(30));
		BookingTerms commonThirdParty = terms(3L, null, BookingTermsCode.THIRD_PARTY_PROVISION, NOW.minusDays(1));
		given(loadPort.listActiveForProgram(PROGRAM_UUID))
			.willReturn(List.of(commonPrivacy, programPrivacy, commonThirdParty));

		List<BookingTerms> result = service.listCurrentBookingTerms(PROGRAM_UUID);

		assertThat(result).containsExactly(programPrivacy, commonThirdParty);
	}

	@Test
	void 약관을_등록하면_요청자가_등록자이고_저장_결과를_돌려준다() {
		CreateBookingTermsCommand command = new CreateBookingTermsCommand(PROGRAM_UUID,
			BookingTermsCode.PRIVACY_REQUIRED, "제목", "본문", "1.0", true, NOW.plusDays(7), ADMIN_UUID);
		given(savePort.save(any())).willAnswer(invocation -> invocation.getArgument(0));

		BookingTerms result = service.createBookingTerms(command);

		assertThat(result.getProgramUuid()).isEqualTo(PROGRAM_UUID);
		assertThat(result.getVersion()).isEqualTo("1.0");
		assertThat(result.getEffectiveAt()).isEqualTo(NOW.plusDays(7));
		assertThat(result.getCreatedBy()).isEqualTo(ADMIN_UUID);
		assertThat(result.getUpdatedBy()).isEqualTo(ADMIN_UUID);
	}

	@Test
	void 고정_시각과_같은_적용_시작으로_등록하면_VALIDATION_FAILED이고_저장하지_않는다() {
		CreateBookingTermsCommand command = new CreateBookingTermsCommand(null, BookingTermsCode.PRIVACY_REQUIRED,
			"제목", "본문", "1.0", true, NOW, ADMIN_UUID);

		assertThatThrownBy(() -> service.createBookingTerms(command))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
		verify(savePort, never()).save(any());
	}

	@Test
	void 적용_시작을_과거로_수정하면_VALIDATION_FAILED이고_저장하지_않는다() {
		BookingTerms scheduled = terms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.plusDays(1));
		given(loadPort.findByUuid(scheduled.getUuid())).willReturn(Optional.of(scheduled));
		UpdateBookingTermsCommand command = new UpdateBookingTermsCommand(scheduled.getUuid(),
			BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문", "1.1", true, NOW.minusSeconds(1), ADMIN_UUID);

		assertThatThrownBy(() -> service.updateBookingTerms(command))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
		verify(savePort, never()).save(any());
	}

	@Test
	void 적용_시작_전_약관은_수정해_저장한다() {
		BookingTerms scheduled = terms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW.plusDays(1));
		given(loadPort.findByUuid(scheduled.getUuid())).willReturn(Optional.of(scheduled));
		given(savePort.save(any())).willAnswer(invocation -> invocation.getArgument(0));
		UUID editor = UUID.randomUUID();

		service.updateBookingTerms(updateCommand(scheduled.getUuid(), editor));

		ArgumentCaptor<BookingTerms> saved = ArgumentCaptor.forClass(BookingTerms.class);
		verify(savePort).save(saved.capture());
		assertThat(saved.getValue().getTitle()).isEqualTo("새 제목");
		assertThat(saved.getValue().getUpdatedBy()).isEqualTo(editor);
	}

	@Test
	void 적용_중인_약관을_수정하면_TERMS_NOT_MODIFIABLE이고_저장하지_않는다() {
		BookingTerms inEffect = terms(1L, null, BookingTermsCode.PRIVACY_REQUIRED, NOW);
		given(loadPort.findByUuid(inEffect.getUuid())).willReturn(Optional.of(inEffect));

		assertThatThrownBy(() -> service.updateBookingTerms(updateCommand(inEffect.getUuid(), ADMIN_UUID)))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.TERMS_NOT_MODIFIABLE);
		verify(savePort, never()).save(any());
	}

	@Test
	void 없는_약관을_수정하면_TERMS_NOT_FOUND다() {
		UUID unknown = UUID.randomUUID();
		given(loadPort.findByUuid(unknown)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.updateBookingTerms(updateCommand(unknown, ADMIN_UUID)))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException)e).getErrorCode())
			.isEqualTo(ErrorCode.TERMS_NOT_FOUND);
	}

	private UpdateBookingTermsCommand updateCommand(UUID bookingTermsUuid, UUID editor) {
		return new UpdateBookingTermsCommand(bookingTermsUuid, BookingTermsCode.PRIVACY_REQUIRED, "새 제목", "새 본문",
			"1.1", true, NOW.plusDays(2), editor);
	}

	private BookingTerms terms(Long id, UUID programUuid, BookingTermsCode code, LocalDateTime effectiveAt) {
		return BookingTerms.builder()
			.id(id)
			.uuid(UUID.randomUUID())
			.programUuid(programUuid)
			.code(code)
			.title("제목")
			.content("본문")
			.version("1.0")
			.required(true)
			.active(true)
			.effectiveAt(effectiveAt)
			.createdBy(ADMIN_UUID)
			.updatedBy(ADMIN_UUID)
			.build();
	}
}
