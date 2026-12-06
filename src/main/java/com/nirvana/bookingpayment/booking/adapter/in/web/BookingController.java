package com.nirvana.bookingpayment.booking.adapter.in.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingParticipantRequest;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CreateBookingRequest;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.BookingResultResponse;
import com.nirvana.bookingpayment.booking.adapter.in.web.dto.CreateBookingResponse;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingCommand;
import com.nirvana.bookingpayment.booking.application.port.in.CreateBookingUseCase;
import com.nirvana.bookingpayment.booking.application.port.in.GetBookingUseCase;
import com.nirvana.bookingpayment.global.auth.AccountType;
import com.nirvana.bookingpayment.global.auth.CurrentAccount;
import com.nirvana.bookingpayment.global.auth.LoginAccount;
import com.nirvana.bookingpayment.global.auth.RequireAccountType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;
import com.nirvana.bookingpayment.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "예약", description = "예약 신청과 본인 예약 조회")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/bookings")
public class BookingController {

	private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
	// DDL bookings.idempotencyKey VARCHAR(100)
	private static final int IDEMPOTENCY_KEY_MAX_LENGTH = 100;

	private final CreateBookingUseCase createBookingUseCase;
	private final GetBookingUseCase getBookingUseCase;

	@Operation(summary = "예약 신청",
		description = "회차 좌석을 차감하고 결제대기 예약과 참가자·약관 동의·상태 이력을 저장한다. "
			+ "금액은 서버가 가격 사본으로 계산하고, 결제 만료 시각은 신청 3시간 뒤다. "
			+ "Idempotency-Key 헤더가 필요하고, 같은 키로 다시 보내면 처음 만든 예약을 그대로 돌려준다. (BK-07)")
	@RequireAccountType(AccountType.USER)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<CreateBookingResponse> createBooking(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@RequestHeader(IDEMPOTENCY_KEY_HEADER) String idempotencyKey,
		@Valid @RequestBody CreateBookingRequest request) {
		validateIdempotencyKey(idempotencyKey);
		CreateBookingCommand command = toCommand(request, account, idempotencyKey);
		return ApiResponse.success(CreateBookingResponse.from(createBookingUseCase.createBooking(command)));
	}

	@Operation(summary = "예약 결과 조회",
		description = "본인 예약 한 건의 예약번호, 프로그램명, 체험 날짜, 인원, 결제 금액, 상태, 결제 만료 시각을 준다. "
			+ "결제 직후 확정 여부를 다시 확인할 때 쓴다. 남의 예약이나 없는 예약은 404다. (BK-09)")
	@RequireAccountType(AccountType.USER)
	@GetMapping("/{bookingUuid}")
	public ApiResponse<BookingResultResponse> getBooking(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@PathVariable UUID bookingUuid) {
		return ApiResponse.success(
			BookingResultResponse.from(getBookingUseCase.getBooking(bookingUuid, account.accountId())));
	}

	private void validateIdempotencyKey(String idempotencyKey) {
		if (idempotencyKey.isBlank() || idempotencyKey.length() > IDEMPOTENCY_KEY_MAX_LENGTH) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED);
		}
	}

	private CreateBookingCommand toCommand(CreateBookingRequest request, CurrentAccount account, String idempotencyKey) {
		return new CreateBookingCommand(account.accountId(), idempotencyKey, request.programUuid(),
			request.scheduleUuid(), request.adultCount(), request.youthCount(), request.contactName(),
			request.contactPhone(), request.contactAge(), request.contactGender(), request.contactType(),
			request.contactCountryCode(), request.contactRegion(), request.contactEmail(), request.requestNote(),
			request.participants().stream().map(this::toParticipant).toList(), request.agreedTermsUuids());
	}

	private CreateBookingCommand.Participant toParticipant(BookingParticipantRequest participant) {
		return new CreateBookingCommand.Participant(participant.representative(), participant.name(),
			participant.age(), participant.gender(), participant.countryCode(), participant.phone(),
			participant.email(), participant.type());
	}
}
