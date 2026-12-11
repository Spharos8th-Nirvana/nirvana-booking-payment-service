package com.nirvana.bookingpayment.booking.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.nirvana.bookingpayment.booking.application.port.in.BookingContact;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingDetail;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSearchCondition;
import com.nirvana.bookingpayment.booking.application.port.in.OperatorBookingSummary;
import com.nirvana.bookingpayment.booking.application.port.out.BookingPaymentInfo;
import com.nirvana.bookingpayment.booking.application.port.out.CheckOperatorPermissionPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPaymentInfoPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadBookingPort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadSaleReferencePort;
import com.nirvana.bookingpayment.booking.application.port.out.LoadScheduleInventoryPort;
import com.nirvana.bookingpayment.booking.application.port.out.OperatorPermission;
import com.nirvana.bookingpayment.booking.domain.model.Booking;
import com.nirvana.bookingpayment.booking.domain.model.BookingParticipant;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.BookingStatusHistory;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.booking.domain.model.ScheduleInventory;
import com.nirvana.bookingpayment.booking.domain.model.TempleGate;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

// 운영자 예약 목록·상세·연락처 보기의 권한 분기, 마스킹, 결제 정보 포함 여부, 취소 사유 표시를 본다. (BK-21, BK-22, BK-23)
class OperatorBookingQueryServiceTest {

	private static final UUID OPERATOR_UUID = UUID.fromString("3f2504e0-4f89-41d3-9a0c-0305e82c3301");
	private static final UUID TEMPLE_UUID = UUID.fromString("22222222-0000-0000-0000-000000000001");
	private static final UUID SCHEDULE_UUID = UUID.fromString("33333333-0000-0000-0000-000000000001");
	private static final LocalDate START_DATE = LocalDate.of(2027, 2, 4);
	private static final LocalDate END_DATE = LocalDate.of(2027, 2, 5);
	private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);
	private static final OperatorBookingSearchCondition CONDITION = new OperatorBookingSearchCondition(TEMPLE_UUID,
		null, null, null, null, null, null);

	private final LoadBookingPort loadBookingPort = mock(LoadBookingPort.class);
	private final LoadScheduleInventoryPort loadScheduleInventoryPort = mock(LoadScheduleInventoryPort.class);
	private final LoadSaleReferencePort loadSaleReferencePort = mock(LoadSaleReferencePort.class);
	private final LoadBookingPaymentInfoPort loadBookingPaymentInfoPort = mock(LoadBookingPaymentInfoPort.class);
	private final CheckOperatorPermissionPort checkOperatorPermissionPort = mock(CheckOperatorPermissionPort.class);

	private final OperatorBookingQueryService service = new OperatorBookingQueryService(loadBookingPort,
		loadScheduleInventoryPort, loadSaleReferencePort, loadBookingPaymentInfoPort, checkOperatorPermissionPort);

	@Test
	void 목록은_요청한_사찰의_bookingRead를_확인하고_예약자_이름을_가려_준다() {
		givenPermission(OperatorPermission.BOOKING_READ, true);
		Booking booking = booking(1L, BookingStatus.CONFIRMED);
		givenPage(booking);

		Page<OperatorBookingSummary> page = service.listBookings(OPERATOR_UUID, CONDITION, FIRST_PAGE);

		assertThat(page.getContent()).singleElement().satisfies(summary -> {
			assertThat(summary.bookingUuid()).isEqualTo(booking.getUuid());
			assertThat(summary.templeName()).isEqualTo("봉은사");
			assertThat(summary.contactName()).isEqualTo("홍*동");
			assertThat(summary.startDate()).isEqualTo(START_DATE);
			assertThat(summary.status()).isEqualTo(BookingStatus.CONFIRMED);
			assertThat(summary.cancelByType()).isNull();
			assertThat(summary.cancelReason()).isNull();
		});
		verify(loadBookingPort, never()).listCancelHistories(any());
	}

	@Test
	void 취소된_예약은_취소_주체와_사유를_주고_시스템_취소는_기한_만료로_보여_준다() {
		givenPermission(OperatorPermission.BOOKING_READ, true);
		Booking byOperator = booking(1L, BookingStatus.CANCELED);
		Booking expired = booking(2L, BookingStatus.CANCELED);
		givenPage(byOperator, expired);
		when(loadBookingPort.listCancelHistories(any())).thenReturn(List.of(
			cancelHistory(1L, UpdateByType.OPERATOR, "사찰 사정"),
			cancelHistory(2L, UpdateByType.SYSTEM, "결제 기한 만료")));

		List<OperatorBookingSummary> content = service.listBookings(OPERATOR_UUID, CONDITION, FIRST_PAGE)
			.getContent();

		assertThat(content).extracting(OperatorBookingSummary::cancelByType, OperatorBookingSummary::cancelReason)
			.containsExactly(
				tuple(UpdateByType.OPERATOR, "사찰 사정"),
				tuple(UpdateByType.SYSTEM, "기한 만료"));
	}

	@Test
	void 목록_권한이_없거나_다른_사찰이면_403이고_예약을_읽지_않는다() {
		givenPermission(OperatorPermission.BOOKING_READ, false);

		assertThatThrownBy(() -> service.listBookings(OPERATOR_UUID, CONDITION, FIRST_PAGE))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_ACCESS_DENIED));
		verifyNoInteractions(loadBookingPort);
	}

	@Test
	void Member_장애면_목록은_503이다() {
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, TEMPLE_UUID, OperatorPermission.BOOKING_READ))
			.thenThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		assertThatThrownBy(() -> service.listBookings(OPERATOR_UUID, CONDITION, FIRST_PAGE))
			.isInstanceOfSatisfying(BusinessException.class, exception -> assertThat(exception.getErrorCode())
				.isEqualTo(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));
		verifyNoInteractions(loadBookingPort);
	}

	@Test
	void 상세는_이름_연락처를_가리고_paymentRead가_있으면_결제_정보를_넣는다() {
		Booking booking = givenDetailBooking();
		givenPermission(OperatorPermission.BOOKING_READ, true);
		givenPermission(OperatorPermission.PAYMENT_READ, true);
		BookingPaymentInfo payment = new BookingPaymentInfo(UUID.randomUUID(), "VIRTUAL_ACCOUNT", 80_000,
			"WAITING_DEPOSIT", LocalDateTime.of(2027, 1, 5, 4, 0));
		when(loadBookingPaymentInfoPort.findPaymentInfo(booking.getUuid(), booking.getUserUuid(), null))
			.thenReturn(Optional.of(payment));

		OperatorBookingDetail detail = service.getBookingDetail(booking.getUuid(), OPERATOR_UUID);

		assertThat(detail.bookingNumber()).isEqualTo("BK20270105AAAA2222");
		assertThat(detail.startDate()).isEqualTo(START_DATE);
		assertThat(detail.endDate()).isEqualTo(END_DATE);
		assertThat(detail.contact()).isEqualTo(new OperatorBookingDetail.Contact("홍*동", "010****5678",
			"ho**@example.com"));
		assertThat(detail.requestNote()).isEqualTo("채식");
		assertThat(detail.participants()).containsExactly(
			new OperatorBookingDetail.Participant(true, "홍*동", 30, ParticipantType.ADULT, Gender.MALE));
		assertThat(detail.statusHistories()).singleElement()
			.satisfies(history -> assertThat(history.status()).isEqualTo(BookingStatus.PENDING_PAYMENT));
		assertThat(detail.payment()).isEqualTo(payment);
	}

	@Test
	void paymentRead가_없으면_결제_정보를_읽지_않고_null이다() {
		Booking booking = givenDetailBooking();
		givenPermission(OperatorPermission.BOOKING_READ, true);
		givenPermission(OperatorPermission.PAYMENT_READ, false);

		OperatorBookingDetail detail = service.getBookingDetail(booking.getUuid(), OPERATOR_UUID);

		assertThat(detail.payment()).isNull();
		verifyNoInteractions(loadBookingPaymentInfoPort);
	}

	@Test
	void paymentRead를_확인할_수_없으면_결제_정보만_빼고_상세는_준다() {
		Booking booking = givenDetailBooking();
		givenPermission(OperatorPermission.BOOKING_READ, true);
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, TEMPLE_UUID, OperatorPermission.PAYMENT_READ))
			.thenThrow(new BusinessException(ErrorCode.OPERATOR_PERMISSION_UNAVAILABLE));

		OperatorBookingDetail detail = service.getBookingDetail(booking.getUuid(), OPERATOR_UUID);

		assertThat(detail.bookingUuid()).isEqualTo(booking.getUuid());
		assertThat(detail.payment()).isNull();
		verifyNoInteractions(loadBookingPaymentInfoPort);
	}

	@Test
	void 상세_권한이_없으면_403이고_결제_권한은_묻지_않는다() {
		Booking booking = givenDetailBooking();
		givenPermission(OperatorPermission.BOOKING_READ, false);

		assertThatThrownBy(() -> service.getBookingDetail(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_ACCESS_DENIED));
		verify(checkOperatorPermissionPort, never()).hasPermission(OPERATOR_UUID, TEMPLE_UUID,
			OperatorPermission.PAYMENT_READ);
		verifyNoInteractions(loadBookingPaymentInfoPort);
	}

	@Test
	void 예약이_없으면_상세와_연락처는_404이고_권한을_묻지_않는다() {
		UUID missing = UUID.randomUUID();
		when(loadBookingPort.findBooking(missing)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.getBookingDetail(missing, OPERATOR_UUID))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_FOUND));
		assertThatThrownBy(() -> service.getBookingContact(missing, OPERATOR_UUID))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_FOUND));
		verifyNoInteractions(checkOperatorPermissionPort);
	}

	@Test
	void 연락처_보기는_bookingRead가_있으면_가리지_않은_값을_준다() {
		Booking booking = givenDetailBooking();
		givenPermission(OperatorPermission.BOOKING_READ, true);

		BookingContact contact = service.getBookingContact(booking.getUuid(), OPERATOR_UUID);

		assertThat(contact).isEqualTo(new BookingContact("홍길동", "01012345678", "hong@example.com"));
	}

	@Test
	void 연락처_보기_권한이_없으면_403이다() {
		Booking booking = givenDetailBooking();
		givenPermission(OperatorPermission.BOOKING_READ, false);

		assertThatThrownBy(() -> service.getBookingContact(booking.getUuid(), OPERATOR_UUID))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_ACCESS_DENIED));
	}

	private void givenPermission(OperatorPermission permission, boolean allowed) {
		when(checkOperatorPermissionPort.hasPermission(OPERATOR_UUID, TEMPLE_UUID, permission)).thenReturn(allowed);
	}

	private void givenPage(Booking... bookings) {
		when(loadBookingPort.searchTempleBookings(CONDITION, FIRST_PAGE))
			.thenReturn(new PageImpl<>(List.of(bookings), FIRST_PAGE, bookings.length));
		when(loadSaleReferencePort.findTempleGate(TEMPLE_UUID)).thenReturn(Optional.of(
			TempleGate.builder().templeUuid(TEMPLE_UUID).templeName("봉은사").build()));
		when(loadScheduleInventoryPort.listByScheduleUuids(any())).thenReturn(List.of(schedule()));
	}

	private Booking givenDetailBooking() {
		Booking booking = booking(1L, BookingStatus.PENDING_PAYMENT);
		when(loadBookingPort.findBooking(booking.getUuid())).thenReturn(Optional.of(booking));
		when(loadScheduleInventoryPort.findByScheduleUuid(SCHEDULE_UUID)).thenReturn(Optional.of(schedule()));
		when(loadBookingPort.listParticipants(1L)).thenReturn(List.of(BookingParticipant.builder()
			.id(10L)
			.bookingId(1L)
			.representative(true)
			.name("홍길동")
			.age(30)
			.gender(Gender.MALE)
			.phone("01012345678")
			.type(ParticipantType.ADULT)
			.price(80_000)
			.build()));
		when(loadBookingPort.listStatusHistories(1L)).thenReturn(List.of(
			BookingStatusHistory.builder().id(100L).bookingId(1L).status(BookingStatus.PENDING_PAYMENT)
				.updateByType(UpdateByType.USER).createdAt(LocalDateTime.of(2027, 1, 5, 1, 0)).build()));
		return booking;
	}

	private static BookingStatusHistory cancelHistory(Long bookingId, UpdateByType updateByType, String reason) {
		return BookingStatusHistory.builder().id(bookingId + 100).bookingId(bookingId).status(BookingStatus.CANCELED)
			.updateByType(updateByType).changeReason(reason).createdAt(LocalDateTime.of(2027, 1, 5, 4, 0)).build();
	}

	private static ScheduleInventory schedule() {
		return ScheduleInventory.builder()
			.scheduleUuid(SCHEDULE_UUID)
			.programUuid(UUID.randomUUID())
			.templeUuid(TEMPLE_UUID)
			.startDate(START_DATE)
			.endDate(END_DATE)
			.capacity(20)
			.build();
	}

	private static Booking booking(Long id, BookingStatus status) {
		return Booking.builder()
			.id(id)
			.uuid(UUID.randomUUID())
			.bookingNumber("BK20270105AAAA2222")
			.scheduleUuid(SCHEDULE_UUID)
			.userUuid(UUID.randomUUID())
			.programUuid(UUID.randomUUID())
			.templeUuid(TEMPLE_UUID)
			.programTitle("템플스테이")
			.adultCount(1)
			.totalPrice(80_000)
			.status(status)
			.contactName("홍길동")
			.contactPhone("01012345678")
			.contactEmail("hong@example.com")
			.requestNote("채식")
			.build();
	}
}
