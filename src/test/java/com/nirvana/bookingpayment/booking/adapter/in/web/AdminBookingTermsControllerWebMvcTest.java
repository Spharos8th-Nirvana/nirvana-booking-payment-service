package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsCommand;
import com.nirvana.bookingpayment.booking.application.port.in.UpdateBookingTermsUseCase;
import com.nirvana.bookingpayment.booking.domain.model.BookingTerms;
import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
import com.nirvana.internalauth.AccountType;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 관리자 약관 등록·수정의 권한, 요청 검증, 오류 응답을 확인한다. DB 연결이 필요 없다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = AdminBookingTermsController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class AdminBookingTermsControllerWebMvcTest {

	private static final String URL = "/api/v1/admin/booking-terms";
	private static final UUID ADMIN_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final String VALID_BODY = """
		{
		  "code": "PRIVACY_REQUIRED",
		  "title": "개인정보 수집·이용 동의 (필수)",
		  "content": "본문",
		  "version": "2.0",
		  "required": true,
		  "effectiveAt": "2027-01-01T00:00:00Z"
		}
		""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CreateBookingTermsUseCase createBookingTermsUseCase;

	@MockitoBean
	private UpdateBookingTermsUseCase updateBookingTermsUseCase;

	@Test
	void 관리자가_약관을_등록하면_201이고_요청자가_등록자다() throws Exception {
		given(createBookingTermsUseCase.createBookingTerms(any())).willReturn(savedTerms());

		mockMvc.perform(asAdmin(post(URL)).content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.version").value("2.0"))
			.andExpect(jsonPath("$.data.effectiveAt").value("2027-01-01T00:00:00Z"));

		ArgumentCaptor<CreateBookingTermsCommand> command = ArgumentCaptor.forClass(CreateBookingTermsCommand.class);
		verify(createBookingTermsUseCase).createBookingTerms(command.capture());
		assertThat(command.getValue().createdBy()).isEqualTo(ADMIN_UUID);
		assertThat(command.getValue().programUuid()).isNull();
		assertThat(command.getValue().effectiveAt()).isEqualTo(LocalDateTime.of(2027, 1, 1, 0, 0));
	}

	@Test
	void 등록_요청_값이_틀리면_400이고_필드별_사유를_담는다() throws Exception {
		String invalidBody = """
			{
			  "code": null,
			  "title": "%s",
			  "content": " ",
			  "version": "%s",
			  "required": null
			}
			""".formatted("가".repeat(101), "1".repeat(21));

		mockMvc.perform(asAdmin(post(URL)).content(invalidBody))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details.length()").value(5))
			.andExpect(jsonPath("$.error.details[?(@.field == 'code')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'title')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'content')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'version')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'required')]").exists());
		verifyNoInteractions(createBookingTermsUseCase);
	}

	@Test
	void 수정_요청_값이_틀리면_400이고_필드별_사유를_담는다() throws Exception {
		mockMvc.perform(asAdmin(put(URL + "/" + UUID.randomUUID())).content("{\"title\": \"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[?(@.field == 'title')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'code')]").exists());
		verifyNoInteractions(updateBookingTermsUseCase);
	}

	@Test
	void 인증_헤더가_없으면_401이다() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(createBookingTermsUseCase);
	}

	@Test
	void 관리자가_아니면_403이다() throws Exception {
		mockMvc.perform(withAccount(put(URL + "/" + UUID.randomUUID()), ADMIN_UUID, AccountType.USER)
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(updateBookingTermsUseCase);
	}

	@Test
	void 관리자가_약관을_수정하면_200이고_요청자가_수정자다() throws Exception {
		UUID termsUuid = UUID.randomUUID();
		given(updateBookingTermsUseCase.updateBookingTerms(any())).willReturn(savedTerms());

		mockMvc.perform(asAdmin(put(URL + "/" + termsUuid)).content(VALID_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.title").value("개인정보 수집·이용 동의 (필수)"));

		ArgumentCaptor<UpdateBookingTermsCommand> command = ArgumentCaptor.forClass(UpdateBookingTermsCommand.class);
		verify(updateBookingTermsUseCase).updateBookingTerms(command.capture());
		assertThat(command.getValue().bookingTermsUuid()).isEqualTo(termsUuid);
		assertThat(command.getValue().updatedBy()).isEqualTo(ADMIN_UUID);
	}

	@Test
	void 적용_중인_약관을_수정하면_409다() throws Exception {
		given(updateBookingTermsUseCase.updateBookingTerms(any()))
			.willThrow(new BusinessException(ErrorCode.TERMS_NOT_MODIFIABLE));

		mockMvc.perform(asAdmin(put(URL + "/" + UUID.randomUUID())).content(VALID_BODY))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("TERMS_NOT_MODIFIABLE"));
	}

	@Test
	void 적용_시작_시각이_지났으면_400_VALIDATION_FAILED다() throws Exception {
		given(createBookingTermsUseCase.createBookingTerms(any()))
			.willThrow(new BusinessException(ErrorCode.VALIDATION_FAILED));

		mockMvc.perform(asAdmin(post(URL)).content(VALID_BODY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
	}

	@Test
	void 없는_약관을_수정하면_404다() throws Exception {
		given(updateBookingTermsUseCase.updateBookingTerms(any()))
			.willThrow(new BusinessException(ErrorCode.TERMS_NOT_FOUND));

		mockMvc.perform(asAdmin(put(URL + "/" + UUID.randomUUID())).content(VALID_BODY))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("TERMS_NOT_FOUND"));
	}

	private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
		return withAccount(request, ADMIN_UUID, AccountType.ADMIN)
			.contentType(MediaType.APPLICATION_JSON);
	}

	private BookingTerms savedTerms() {
		return BookingTerms.create(null, BookingTermsCode.PRIVACY_REQUIRED, "개인정보 수집·이용 동의 (필수)", "본문", "2.0",
			true, LocalDateTime.of(2027, 1, 1, 0, 0), ADMIN_UUID, LocalDateTime.of(2026, 12, 1, 0, 0));
	}
}
