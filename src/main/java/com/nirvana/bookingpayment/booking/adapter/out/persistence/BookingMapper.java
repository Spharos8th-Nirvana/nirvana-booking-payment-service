package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.nirvana.bookingpayment.booking.domain.model.Booking;

// 도메인 Booking과 BookingJpaEntity를 오간다. 저장할 때 모든 컬럼을 덮어쓰므로 빠짐없이 옮긴다.
@Component
public class BookingMapper {

	public Booking toDomain(BookingJpaEntity entity) {
		return Booking.builder()
			.id(entity.getId())
			.uuid(entity.getUuid())
			.bookingNumber(entity.getBookingNumber())
			.scheduleUuid(entity.getScheduleUuid())
			.userUuid(entity.getUserUuid())
			.programUuid(entity.getProgramUuid())
			.templeUuid(entity.getTempleUuid())
			.programTitle(entity.getProgramTitle())
			.adultCount(entity.getAdultCount())
			.youthCount(entity.getYouthCount())
			.totalPrice(entity.getTotalPrice())
			.status(entity.getStatus())
			.contactName(entity.getContactName())
			.contactPhone(entity.getContactPhone())
			.contactAge(entity.getContactAge())
			.contactGender(entity.getContactGender())
			.contactType(entity.getContactType())
			.contactCountryCode(entity.getContactCountryCode())
			.contactRegion(entity.getContactRegion())
			.contactEmail(entity.getContactEmail())
			.requestNote(entity.getRequestNote())
			.expiresAt(entity.getExpiresAt())
			.idempotencyKey(entity.getIdempotencyKey())
			.policySetUuid(entity.getPolicySetUuid())
			.confirmedPaymentUuid(entity.getConfirmedPaymentUuid())
			.refundPolicySnapshot(entity.getRefundPolicySnapshot())
			.version(entity.getVersion())
			.build();
	}

	public BookingJpaEntity toJpaEntity(Booking booking) {
		return BookingJpaEntity.builder()
			.id(booking.getId())
			.uuid(booking.getUuid())
			.bookingNumber(booking.getBookingNumber())
			.scheduleUuid(booking.getScheduleUuid())
			.userUuid(booking.getUserUuid())
			.programUuid(booking.getProgramUuid())
			.templeUuid(booking.getTempleUuid())
			.programTitle(booking.getProgramTitle())
			.adultCount(booking.getAdultCount())
			.youthCount(booking.getYouthCount())
			.totalPrice(booking.getTotalPrice())
			.status(booking.getStatus())
			.contactName(booking.getContactName())
			.contactPhone(booking.getContactPhone())
			.contactAge(booking.getContactAge())
			.contactGender(booking.getContactGender())
			.contactType(booking.getContactType())
			.contactCountryCode(booking.getContactCountryCode())
			.contactRegion(booking.getContactRegion())
			.contactEmail(booking.getContactEmail())
			.requestNote(booking.getRequestNote())
			.expiresAt(booking.getExpiresAt())
			.idempotencyKey(booking.getIdempotencyKey())
			.policySetUuid(booking.getPolicySetUuid())
			.confirmedPaymentUuid(booking.getConfirmedPaymentUuid())
			.refundPolicySnapshot(booking.getRefundPolicySnapshot())
			.version(booking.getVersion())
			.build();
	}
}
