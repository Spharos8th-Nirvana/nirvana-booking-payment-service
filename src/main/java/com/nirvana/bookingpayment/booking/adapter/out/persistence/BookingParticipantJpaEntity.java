package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

// bookingParticipants 테이블 모양만 맡는다. 예약은 JPA 관계 없이 bookingId로 가리킨다.
// 생성 칼럼 representativeOfBookingId는 DB가 계산하므로 매핑하지 않는다.
@Getter
@Entity
@Table(name = "bookingParticipants")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookingParticipantJpaEntity extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long bookingId;

	@Column(name = "isRepresentative", nullable = false)
	private boolean representative;

	@Column(nullable = false, length = 50)
	private String name;

	@Column(nullable = false)
	private int age;

	@Enumerated(EnumType.STRING)
	private Gender gender;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 2)
	private String countryCode;

	@Column(length = 20)
	private String phone;

	@Column(length = 255)
	private String email;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ParticipantType type;

	@Column(nullable = false)
	private int price;

	@Builder(access = AccessLevel.PACKAGE)
	private BookingParticipantJpaEntity(Long id, Long bookingId, boolean representative, String name, int age,
		Gender gender, String countryCode, String phone, String email, ParticipantType type, int price) {
		this.id = id;
		this.bookingId = bookingId;
		this.representative = representative;
		this.name = name;
		this.age = age;
		this.gender = gender;
		this.countryCode = countryCode;
		this.phone = phone;
		this.email = email;
		this.type = type;
		this.price = price;
	}
}
