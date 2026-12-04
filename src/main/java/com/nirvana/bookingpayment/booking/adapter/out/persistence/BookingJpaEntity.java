package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.Gender;
import com.nirvana.bookingpayment.booking.domain.model.ParticipantType;
import com.nirvana.bookingpayment.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

// bookings 테이블 모양만 맡는다. 규칙은 도메인 Booking에 있다.
@Getter
@Entity
@Table(name = "bookings", uniqueConstraints = @UniqueConstraint(name = "UK_bookings_user_idempotency",
	columnNames = {"userUuid", "idempotencyKey"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookingJpaEntity extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID uuid;

	@Column(nullable = false, updatable = false, length = 30)
	private String bookingNumber;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID scheduleUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID userUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID programUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID templeUuid;

	@Column(nullable = false, length = 150)
	private String programTitle;

	@Column(nullable = false)
	private int adultCount;

	@Column(nullable = false)
	private int youthCount;

	@Column(nullable = false)
	private int totalPrice;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private BookingStatus status;

	@Column(nullable = false, length = 50)
	private String contactName;

	@Column(nullable = false, length = 20)
	private String contactPhone;

	private Integer contactAge;

	@Enumerated(EnumType.STRING)
	private Gender contactGender;

	@Enumerated(EnumType.STRING)
	private ParticipantType contactType;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 2)
	private String contactCountryCode;

	@Column(length = 50)
	private String contactRegion;

	@Column(length = 255)
	private String contactEmail;

	@Column(length = 200)
	private String requestNote;

	@Column(nullable = false, updatable = false)
	private LocalDateTime expiresAt;

	@Column(nullable = false, updatable = false, length = 100)
	private String idempotencyKey;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID policySetUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 36)
	private UUID confirmedPaymentUuid;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false)
	private String refundPolicySnapshot;

	// 결제 결과 반영과 취소가 겹쳐도 한쪽 변경을 덮어쓰지 않게 낙관적 잠금으로 쓴다.
	@Version
	@Column(nullable = false)
	private Integer version;

	@Builder(access = AccessLevel.PACKAGE)
	private BookingJpaEntity(Long id, UUID uuid, String bookingNumber, UUID scheduleUuid, UUID userUuid,
		UUID programUuid, UUID templeUuid, String programTitle, int adultCount, int youthCount, int totalPrice,
		BookingStatus status, String contactName, String contactPhone, Integer contactAge, Gender contactGender,
		ParticipantType contactType, String contactCountryCode, String contactRegion, String contactEmail,
		String requestNote, LocalDateTime expiresAt, String idempotencyKey, UUID policySetUuid,
		UUID confirmedPaymentUuid, String refundPolicySnapshot, Integer version) {
		this.id = id;
		this.uuid = uuid;
		this.bookingNumber = bookingNumber;
		this.scheduleUuid = scheduleUuid;
		this.userUuid = userUuid;
		this.programUuid = programUuid;
		this.templeUuid = templeUuid;
		this.programTitle = programTitle;
		this.adultCount = adultCount;
		this.youthCount = youthCount;
		this.totalPrice = totalPrice;
		this.status = status;
		this.contactName = contactName;
		this.contactPhone = contactPhone;
		this.contactAge = contactAge;
		this.contactGender = contactGender;
		this.contactType = contactType;
		this.contactCountryCode = contactCountryCode;
		this.contactRegion = contactRegion;
		this.contactEmail = contactEmail;
		this.requestNote = requestNote;
		this.expiresAt = expiresAt;
		this.idempotencyKey = idempotencyKey;
		this.policySetUuid = policySetUuid;
		this.confirmedPaymentUuid = confirmedPaymentUuid;
		this.refundPolicySnapshot = refundPolicySnapshot;
		this.version = version;
	}
}
