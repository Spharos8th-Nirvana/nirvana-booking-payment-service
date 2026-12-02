package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.booking.domain.model.BookingStatus;
import com.nirvana.bookingpayment.booking.domain.model.UpdateByType;
import com.nirvana.bookingpayment.global.entity.BaseCreatedEntity;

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

// bookingStatusHistories 테이블 모양만 맡는다. 예약은 JPA 관계 없이 bookingId로 가리킨다.
@Getter
@Entity
@Table(name = "bookingStatusHistories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookingStatusHistoryJpaEntity extends BaseCreatedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long bookingId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private UpdateByType updateByType;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(updatable = false, length = 36)
	private UUID updateBy;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private BookingStatus status;

	@Column(updatable = false, length = 255)
	private String changeReason;

	@Builder(access = AccessLevel.PACKAGE)
	private BookingStatusHistoryJpaEntity(Long id, Long bookingId, UpdateByType updateByType, UUID updateBy,
		BookingStatus status, String changeReason) {
		this.id = id;
		this.bookingId = bookingId;
		this.updateByType = updateByType;
		this.updateBy = updateBy;
		this.status = status;
		this.changeReason = changeReason;
	}
}
