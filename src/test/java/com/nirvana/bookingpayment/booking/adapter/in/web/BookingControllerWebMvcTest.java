package com.nirvana.bookingpayment.booking.adapter.in.web;

import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.SECRET_PROPERTY;
import static com.nirvana.bookingpayment.global.auth.InternalAuthTestHeaders.withAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.nirvana.bookingpayment.booking.application.port.in.BookingCancellation;
import com.nirvana.bookingpayment.booking.application.port.in.BookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.BookingResult;
import com.nirvana.bookingpayment.booking.application.port.in.BookingSummary;
import com.nirvana.bookingpayment.booking.application.port.in.CancelBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingDetailUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.ListMyBookingsUseCase;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.RefundRule;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.InternalAuthFilter;
import com.nirvana.bookingpayment.global.config.JacksonTimeConfig;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 예약 신청 API의 권한, 요청 검증, 응답 형식을 확인한다. DB 연결이 필요 없다.
@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = BookingController.class, properties = SECRET_PROPERTY)
@Import(JacksonTimeConfig.class)
class BookingControllerWebMvcTest {

	private static final String URL = "/api/v1/bookings";
	private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
	private static final UUID USER_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID PROGRAM_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("44444444-0000-0000-0000-000000000001");
	private static final UUID BOOKING_UUID = UUID.fromString("66666666-0000-0000-0000-000000000001");
	private static final String CANCEL_URL = URL + "/66666666-0000-0000-0000-000000000001/cancel";
	private static final String CANCEL_BODY = "{\"cancelReason\": \"일정 변경\"}";
	private static final String VALID_BODY = """
		{
		  "programUuid": "22222222-0000-0000-0000-000000000001",
		  "scheduleUuid": "44444444-0000-0000-0000-000000000001",
		  "adultCount": 1,
		  "youthCount": 1,
		  "contactName": "홍길동",
		  "contactPhone": "010-1234-5678",
		  "participants": [
		    {"representative": true, "name": "홍길동", "age": 30, "type": "ADULT"},
		    {"representative": false, "name": "홍길순", "age": 15, "type": "YOUTH"}
		  ],
		  "agreedTermsUuids": ["55555555-0000-0000-0000-000000000001"]
		}
		""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CreateBookingUseCase createBookingUseCase;

	@MockitoBean
	private GetBookingUseCase getBookingUseCase;

	@MockitoBean
	private ListMyBookingsUseCase listMyBookingsUseCase;

	@MockitoBean
	private GetBookingDetailUseCase getBookingDetailUseCase;

	@MockitoBean
	private CancelBookingUseCase cancelBookingUseCase;

	@Test
	void 사용자가_예약을_신청하면_201이고_예약번호_상태_금액_결제_만료_시각을_준다() throws Exception {
		given(createBookingUseCase.createBooking(any())).willReturn(savedBooking());

		mockMvc.perform(asUser(post(URL)).content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.bookingNumber").value("BK20270105ABCD2345"))
			.andExpect(jsonPath("$.data.status").value("PENDING_PAYMENT"))
			.andExpect(jsonPath("$.data.totalPrice").value(130000))
			.andExpect(jsonPath("$.data.paymentExpiresAt").value("2027-01-05T04:00:00Z"))
			.andExpect(jsonPath("$.error").doesNotExist());

		ArgumentCaptor<CreateBookingCommand> command = ArgumentCaptor.forClass(CreateBookingCommand.class);
		verify(createBookingUseCase).createBooking(command.capture());
		assertThat(command.getValue().userUuid()).isEqualTo(USER_UUID);
		assertThat(command.getValue().idempotencyKey()).isEqualTo("key-1");
		assertThat(command.getValue().programUuid()).isEqualTo(PROGRAM_UUID);
		assertThat(command.getValue().scheduleUuid()).isEqualTo(SCHEDULE_UUID);
		assertThat(command.getValue().calculateHeadcount()).isEqualTo(2);
		assertThat(command.getValue().participants())
			.extracting(CreateBookingCommand.Participant::name, CreateBookingCommand.Participant::representative)
			.containsExactly(tuple("홍길동", true), tuple("홍길순", false));
		assertThat(command.getValue().agreedTermsUuids())
			.containsExactly(UUID.fromString("55555555-0000-0000-0000-000000000001"));
	}

	@Test
	void 필수_약관에_동의하지_않으면_400과_REQUIRED_TERMS_NOT_AGREED다() throws Exception {
		given(createBookingUseCase.createBooking(any()))
			.willThrow(new BusinessException(ErrorCode.REQUIRED_TERMS_NOT_AGREED));

		mockMvc.perform(asUser(post(URL)).content(VALID_BODY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.data").doesNotExist())
			.andExpect(jsonPath("$.error.code").value("REQUIRED_TERMS_NOT_AGREED"))
			.andExpect(jsonPath("$.error.message").value("필수 약관에 동의해주세요."))
			.andExpect(jsonPath("$.error.details").doesNotExist());
	}

	@Test
	void 같은_멱등키로_다른_예약을_신청하면_409와_BOOKING_IDEMPOTENCY_KEY_REUSED다() throws Exception {
		given(createBookingUseCase.createBooking(any()))
			.willThrow(new BusinessException(ErrorCode.BOOKING_IDEMPOTENCY_KEY_REUSED));

		mockMvc.perform(asUser(post(URL)).content(VALID_BODY))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.data").doesNotExist())
			.andExpect(jsonPath("$.error.code").value("BOOKING_IDEMPOTENCY_KEY_REUSED"))
			.andExpect(jsonPath("$.error.message").value("같은 요청 키로 다른 예약을 신청할 수 없습니다."));
	}

	@Test
	void 적용_중이_아닌_약관을_보내면_404와_TERMS_NOT_FOUND다() throws Exception {
		given(createBookingUseCase.createBooking(any())).willThrow(new BusinessException(ErrorCode.TERMS_NOT_FOUND));

		mockMvc.perform(asUser(post(URL)).content(VALID_BODY))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("TERMS_NOT_FOUND"));
	}

	@Test
	void 요청_값이_틀리면_400이고_필드별_사유를_담는다() throws Exception {
		String invalidBody = """
			{
			  "programUuid": null,
			  "scheduleUuid": "44444444-0000-0000-0000-000000000001",
			  "adultCount": 1,
			  "youthCount": 0,
			  "contactName": "홍",
			  "contactPhone": "02-123",
			  "participants": [],
			  "agreedTermsUuids": []
			}
			""";

		mockMvc.perform(asUser(post(URL)).content(invalidBody))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[?(@.field == 'programUuid')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'contactName')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'contactPhone')]").exists())
			.andExpect(jsonPath("$.error.details[?(@.field == 'participantCountMatched')]").exists());
		verifyNoInteractions(createBookingUseCase);
	}

	@Test
	void 멱등키_헤더가_없으면_400이다() throws Exception {
		mockMvc.perform(withAccount(post(URL), USER_UUID, AccountType.USER)
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false));
		verifyNoInteractions(createBookingUseCase);
	}

	@Test
	void 멱등키가_100자를_넘으면_VALIDATION_FAILED다() throws Exception {
		mockMvc.perform(asUser(post(URL)).header(IDEMPOTENCY_KEY_HEADER, "k".repeat(101)).content(VALID_BODY))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
		verifyNoInteractions(createBookingUseCase);
	}

	@Test
	void 인증_헤더가_없으면_401이다() throws Exception {
		mockMvc.perform(post(URL)
				.contentType(MediaType.APPLICATION_JSON)
				.header(IDEMPOTENCY_KEY_HEADER, "key-1")
				.content(VALID_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(createBookingUseCase);
	}

	@Test
	void 내부_시크릿_없이_신원_헤더만_오면_401_INVALID_INTERNAL_TOKEN이다() throws Exception {
		mockMvc.perform(post(URL)
				.contentType(MediaType.APPLICATION_JSON)
				.header(InternalAuthFilter.USER_ID, USER_UUID.toString())
				.header(InternalAuthFilter.ACCOUNT_TYPE, "USER")
				.header(IDEMPOTENCY_KEY_HEADER, "key-1")
				.content(VALID_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
		verifyNoInteractions(createBookingUseCase);
	}

	@Test
	void 일반_회원이_아니면_403이다() throws Exception {
		mockMvc.perform(withAccount(post(URL), USER_UUID, AccountType.OPERATOR)
				.contentType(MediaType.APPLICATION_JSON)
				.header(IDEMPOTENCY_KEY_HEADER, "key-1")
				.content(VALID_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(createBookingUseCase);
	}

	@Test
	void 좌석이_부족하면_409와_SCHEDULE_SEATS_INSUFFICIENT다() throws Exception {
		given(createBookingUseCase.createBooking(any()))
			.willThrow(new BusinessException(ErrorCode.SCHEDULE_SEATS_INSUFFICIENT));

		mockMvc.perform(asUser(post(URL)).content(VALID_BODY))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("SCHEDULE_SEATS_INSUFFICIENT"));
	}

	@Test
	void 본인_예약_결과를_조회하면_200이고_체험_날짜_인원_금액_상태_결제_만료_시각을_준다() throws Exception {
		given(getBookingUseCase.getBooking(BOOKING_UUID, USER_UUID)).willReturn(bookingResult());

		mockMvc.perform(withAccount(get(URL + "/" + BOOKING_UUID), USER_UUID, AccountType.USER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.bookingNumber").value("BK20270105ABCD2345"))
			.andExpect(jsonPath("$.data.programTitle").value("템플스테이"))
			.andExpect(jsonPath("$.data.startDate").value("2027-02-04"))
			.andExpect(jsonPath("$.data.adultCount").value(1))
			.andExpect(jsonPath("$.data.youthCount").value(1))
			.andExpect(jsonPath("$.data.totalPrice").value(130000))
			.andExpect(jsonPath("$.data.status").value("CONFIRMED"))
			.andExpect(jsonPath("$.data.paymentExpiresAt").value("2027-01-05T04:00:00Z"));
	}

	@Test
	void 남의_예약이나_없는_예약을_조회하면_404와_BOOKING_NOT_FOUND다() throws Exception {
		UUID otherUserUuid = UUID.randomUUID();
		given(getBookingUseCase.getBooking(BOOKING_UUID, otherUserUuid))
			.willThrow(new BusinessException(ErrorCode.BOOKING_NOT_FOUND));

		mockMvc.perform(withAccount(get(URL + "/" + BOOKING_UUID), otherUserUuid, AccountType.USER))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_FOUND"));
	}

	@Test
	void 로그인하지_않고_예약_결과를_조회하면_401이다() throws Exception {
		mockMvc.perform(get(URL + "/" + BOOKING_UUID))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(getBookingUseCase);
	}

	@Test
	void 일반_회원이_아니면_예약_결과를_조회할_수_없다() throws Exception {
		mockMvc.perform(withAccount(get(URL + "/" + BOOKING_UUID), USER_UUID, AccountType.OPERATOR))
			.andExpect(status().isForbidden());
		verifyNoInteractions(getBookingUseCase);
	}

	@Test
	void 내_예약_내역을_조회하면_200이고_컨벤션_페이지_형식으로_준다() throws Exception {
		Pageable pageable = PageRequest.of(1, 5);
		given(listMyBookingsUseCase.listMyBookings(eq(USER_UUID), eq(BookingStatus.CONFIRMED), any()))
			.willReturn(new PageImpl<>(List.of(bookingSummary()), pageable, 6));

		mockMvc.perform(withAccount(get(URL + "/me"), USER_UUID, AccountType.USER)
				.param("status", "CONFIRMED").param("page", "1").param("size", "5"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.content[0].bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.content[0].templeName").value("테스트사찰"))
			.andExpect(jsonPath("$.data.content[0].programTitle").value("템플스테이"))
			.andExpect(jsonPath("$.data.content[0].startDate").value("2027-02-04"))
			.andExpect(jsonPath("$.data.content[0].adultCount").value(1))
			.andExpect(jsonPath("$.data.content[0].youthCount").value(1))
			.andExpect(jsonPath("$.data.content[0].status").value("CONFIRMED"))
			.andExpect(jsonPath("$.data.page").value(1))
			.andExpect(jsonPath("$.data.size").value(5))
			.andExpect(jsonPath("$.data.totalElements").value(6))
			.andExpect(jsonPath("$.data.totalPages").value(2));

		ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
		verify(listMyBookingsUseCase).listMyBookings(eq(USER_UUID), eq(BookingStatus.CONFIRMED), captor.capture());
		assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
		assertThat(captor.getValue().getPageSize()).isEqualTo(5);
	}

	@Test
	void me_경로는_예약_UUID_조회가_아니라_내_예약_내역으로_간다() throws Exception {
		given(listMyBookingsUseCase.listMyBookings(eq(USER_UUID), isNull(), any()))
			.willReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

		mockMvc.perform(withAccount(get(URL + "/me"), USER_UUID, AccountType.USER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.content").isEmpty())
			.andExpect(jsonPath("$.data.totalElements").value(0));
		verifyNoInteractions(getBookingUseCase);
	}

	@Test
	void 없는_상태로_거르면_400이다() throws Exception {
		mockMvc.perform(withAccount(get(URL + "/me"), USER_UUID, AccountType.USER).param("status", "UNKNOWN"))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(listMyBookingsUseCase);
	}

	@Test
	void 로그인하지_않고_내_예약_내역을_조회하면_401이다() throws Exception {
		mockMvc.perform(get(URL + "/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(listMyBookingsUseCase);
	}

	@Test
	void 본인_예약_상세를_조회하면_200이고_참가자_상태_이력_환불_안내를_준다() throws Exception {
		given(getBookingDetailUseCase.getBookingDetail(BOOKING_UUID, USER_UUID)).willReturn(bookingDetail());

		mockMvc.perform(withAccount(get(URL + "/" + BOOKING_UUID + "/detail"), USER_UUID, AccountType.USER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.templeName").value("테스트사찰"))
			.andExpect(jsonPath("$.data.startDate").value("2027-02-04"))
			.andExpect(jsonPath("$.data.contact.name").value("홍길동"))
			.andExpect(jsonPath("$.data.contact.phone").value("01012345678"))
			.andExpect(jsonPath("$.data.participants[0].name").value("홍길동"))
			.andExpect(jsonPath("$.data.participants[0].representative").value(true))
			.andExpect(jsonPath("$.data.participants[0].price").value(80000))
			.andExpect(jsonPath("$.data.statusHistories[0].status").value("PENDING_PAYMENT"))
			.andExpect(jsonPath("$.data.statusHistories[0].createdAt").value("2027-01-05T01:00:00Z"))
			.andExpect(jsonPath("$.data.statusHistories[0].updateByType").value("USER"))
			.andExpect(jsonPath("$.data.statusHistories[0].updateBy").doesNotExist())
			.andExpect(jsonPath("$.data.refundGuide.rules[0].deadlineDaysBefore").value(7))
			.andExpect(jsonPath("$.data.refundGuide.rules[0].refundRate").value(100))
			.andExpect(jsonPath("$.data.refundGuide.daysBeforeStart").value(5))
			.andExpect(jsonPath("$.data.refundGuide.todayRule.refundRate").value(50))
			.andExpect(jsonPath("$.data.refundGuide.refundable").value(true));
	}

	@Test
	void 남의_예약이나_없는_예약의_상세를_조회하면_404다() throws Exception {
		given(getBookingDetailUseCase.getBookingDetail(BOOKING_UUID, USER_UUID))
			.willThrow(new BusinessException(ErrorCode.BOOKING_NOT_FOUND));

		mockMvc.perform(withAccount(get(URL + "/" + BOOKING_UUID + "/detail"), USER_UUID, AccountType.USER))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_FOUND"));
	}

	@Test
	void 로그인하지_않고_예약_상세를_조회하면_401이다() throws Exception {
		mockMvc.perform(get(URL + "/" + BOOKING_UUID + "/detail"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(getBookingDetailUseCase);
	}

	@Test
	void 본인_예약을_취소하면_200이고_취소_상태와_환불률_환불_금액을_준다() throws Exception {
		given(cancelBookingUseCase.cancelBooking(BOOKING_UUID, USER_UUID, "일정 변경"))
			.willReturn(new BookingCancellation(BOOKING_UUID, BookingStatus.CANCELED, 50, 40_000));

		mockMvc.perform(cancelAs(USER_UUID, AccountType.USER).content(CANCEL_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.bookingUuid").value(BOOKING_UUID.toString()))
			.andExpect(jsonPath("$.data.status").value("CANCELED"))
			.andExpect(jsonPath("$.data.refundRate").value(50))
			.andExpect(jsonPath("$.data.refundAmount").value(40000))
			.andExpect(jsonPath("$.error").doesNotExist());
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"cancelReason\": \"  \"}"})
	void 취소_사유가_없거나_공백이면_400_VALIDATION_FAILED이고_cancelReason_사유를_담는다(String body) throws Exception {
		mockMvc.perform(cancelAs(USER_UUID, AccountType.USER).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("cancelReason"))
			.andExpect(jsonPath("$.error.details[0].reason").value("취소 사유를 입력해주세요."));
		verifyNoInteractions(cancelBookingUseCase);
	}

	@Test
	void 취소_사유가_255자를_넘으면_400_VALIDATION_FAILED다() throws Exception {
		String body = "{\"cancelReason\": \"" + "가".repeat(256) + "\"}";

		mockMvc.perform(cancelAs(USER_UUID, AccountType.USER).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value("cancelReason"))
			.andExpect(jsonPath("$.error.details[0].reason").value("취소 사유는 255자 이하로 입력해주세요."));
		verifyNoInteractions(cancelBookingUseCase);
	}

	@Test
	void 남의_예약이나_없는_예약을_취소하면_404_BOOKING_NOT_FOUND다() throws Exception {
		given(cancelBookingUseCase.cancelBooking(any(), any(), any()))
			.willThrow(new BusinessException(ErrorCode.BOOKING_NOT_FOUND));

		mockMvc.perform(cancelAs(USER_UUID, AccountType.USER).content(CANCEL_BODY))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_FOUND"));
	}

	@Test
	void 이미_취소됐거나_취소할_수_없는_상태면_409_BOOKING_NOT_CANCELABLE이다() throws Exception {
		given(cancelBookingUseCase.cancelBooking(any(), any(), any()))
			.willThrow(new BusinessException(ErrorCode.BOOKING_NOT_CANCELABLE));

		mockMvc.perform(cancelAs(USER_UUID, AccountType.USER).content(CANCEL_BODY))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("BOOKING_NOT_CANCELABLE"));
	}

	@ParameterizedTest
	@EnumSource(value = AccountType.class, names = {"ADMIN", "OPERATOR"})
	void 일반_회원이_아니면_예약을_취소할_수_없다(AccountType accountType) throws Exception {
		mockMvc.perform(cancelAs(USER_UUID, accountType).content(CANCEL_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		verifyNoInteractions(cancelBookingUseCase);
	}

	@Test
	void 로그인하지_않고_예약을_취소하면_401이다() throws Exception {
		mockMvc.perform(post(CANCEL_URL).contentType(MediaType.APPLICATION_JSON).content(CANCEL_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verifyNoInteractions(cancelBookingUseCase);
	}

	private MockHttpServletRequestBuilder cancelAs(UUID accountId, AccountType accountType) {
		return withAccount(post(CANCEL_URL), accountId, accountType).contentType(MediaType.APPLICATION_JSON);
	}

	private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request) {
		return withAccount(request, USER_UUID, AccountType.USER)
			.contentType(MediaType.APPLICATION_JSON)
			.header(IDEMPOTENCY_KEY_HEADER, "key-1");
	}

	private Booking savedBooking() {
		return Booking.builder()
			.id(1L)
			.uuid(BOOKING_UUID)
			.bookingNumber("BK20270105ABCD2345")
			.adultCount(1)
			.youthCount(1)
			.totalPrice(130_000)
			.status(BookingStatus.PENDING_PAYMENT)
			.expiresAt(LocalDateTime.of(2027, 1, 5, 4, 0, 0))
			.version(0)
			.build();
	}

	private BookingResult bookingResult() {
		return new BookingResult(BOOKING_UUID, "BK20270105ABCD2345", "템플스테이", LocalDate.of(2027, 2, 4), 1, 1,
			130_000, BookingStatus.CONFIRMED, LocalDateTime.of(2027, 1, 5, 4, 0, 0));
	}

	private BookingSummary bookingSummary() {
		return new BookingSummary(BOOKING_UUID, "테스트사찰", "템플스테이", LocalDate.of(2027, 2, 4), 1, 1,
			BookingStatus.CONFIRMED);
	}

	private BookingDetail bookingDetail() {
		return new BookingDetail(BOOKING_UUID, "BK20270105ABCD2345", "테스트사찰", "템플스테이", LocalDate.of(2027, 2, 4),
			1, 0, 80_000, BookingStatus.CONFIRMED, LocalDateTime.of(2027, 1, 5, 4, 0, 0),
			new BookingDetail.Contact("홍길동", "01012345678", null, null, null, null, null, null, null),
			List.of(new BookingDetail.Participant(true, "홍길동", 30, Gender.MALE, null, null, null,
				ParticipantType.ADULT, 80_000)),
			List.of(new BookingDetail.StatusHistory(BookingStatus.PENDING_PAYMENT, LocalDateTime.of(2027, 1, 5, 1, 0),
				UpdateByType.USER, null)),
			new BookingDetail.RefundGuide(List.of(new RefundRule(7, 100), new RefundRule(3, 50)), 5,
				new RefundRule(3, 50)));
	}
}
