package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

// scheduleInventory 테이블 모양만 맡는다. 규칙은 도메인 ScheduleInventory에 있다.
@Getter
@Entity
@Table(name = "scheduleInventory")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScheduleInventoryJpaEntity extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID scheduleUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID programUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID templeUuid;

	@Column(nullable = false, updatable = false)
	private LocalDate startDate;

	// 회차 종료 시각(UTC). 회차 생성 이벤트에만 들어오고 바꾸지 않는다.
	@Column(updatable = false)
	private LocalDateTime endsAt;

	@Column(nullable = false)
	private int capacity;

	@Column(nullable = false)
	private int saleVersion;

	@Column(nullable = false)
	private int reservedCount;

	@Column(nullable = false)
	private boolean bookable;

	// 행 잠금 없이 저장하는 경로가 다른 변경을 덮어쓰지 않게 낙관적 잠금으로 쓴다.
	@Version
	@Column(nullable = false)
	private Integer version;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 36)
	private UUID updatedBy;

	@Builder(access = AccessLevel.PACKAGE)
	private ScheduleInventoryJpaEntity(Long id, UUID scheduleUuid, UUID programUuid, UUID templeUuid,
		LocalDate startDate, LocalDateTime endsAt, int capacity, int saleVersion, int reservedCount, boolean bookable,
		Integer version, UUID updatedBy) {
		this.id = id;
		this.scheduleUuid = scheduleUuid;
		this.programUuid = programUuid;
		this.templeUuid = templeUuid;
		this.startDate = startDate;
		this.endsAt = endsAt;
		this.capacity = capacity;
		this.saleVersion = saleVersion;
		this.reservedCount = reservedCount;
		this.bookable = bookable;
		this.version = version;
		this.updatedBy = updatedBy;
	}
}
