package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceCategory;
import com.nirvana.bookingpayment.booking.domain.model.ProgramReferenceStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

// programReferences 테이블 모양만 맡는다. updatedAt은 이벤트가 준 시각을 넣으므로 Auditing을 쓰지 않는다.
@Getter
@Entity
@Table(name = "programReferences")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProgramReferenceJpaEntity {

	@Id
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 36)
	private UUID programUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 36)
	private UUID templeUuid;

	@Column(nullable = false, length = 100)
	private String templeName;

	@Column(nullable = false, length = 150)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ProgramReferenceCategory category;

	@Column(nullable = false)
	private int adultPrice;

	@Column(nullable = false)
	private int youthPrice;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ProgramReferenceStatus status;

	@Column(nullable = false)
	private boolean adminSuspended;

	@Column(nullable = false)
	private long sourceVersion;

	@Column(nullable = false)
	private LocalDateTime updatedAt;

	@Builder(access = AccessLevel.PACKAGE)
	private ProgramReferenceJpaEntity(UUID programUuid, UUID templeUuid, String templeName, String name,
		ProgramReferenceCategory category, int adultPrice, int youthPrice, ProgramReferenceStatus status,
		boolean adminSuspended, long sourceVersion, LocalDateTime updatedAt) {
		this.programUuid = programUuid;
		this.templeUuid = templeUuid;
		this.templeName = templeName;
		this.name = name;
		this.category = category;
		this.adultPrice = adultPrice;
		this.youthPrice = youthPrice;
		this.status = status;
		this.adminSuspended = adminSuspended;
		this.sourceVersion = sourceVersion;
		this.updatedAt = updatedAt;
	}
}
