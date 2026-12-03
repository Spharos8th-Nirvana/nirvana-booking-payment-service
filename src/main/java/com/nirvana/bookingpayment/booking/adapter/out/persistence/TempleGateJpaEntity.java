package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.booking.domain.model.TempleGateStatus;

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

// templeGates 테이블 모양만 맡는다. updatedAt은 이벤트가 준 시각을 넣으므로 Auditing을 쓰지 않는다.
@Getter
@Entity
@Table(name = "templeGates")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TempleGateJpaEntity {

	@Id
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 36)
	private UUID templeUuid;

	@Column(nullable = false, length = 100)
	private String templeName;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private TempleGateStatus status;

	@Column(nullable = false)
	private boolean statusChanging;

	private Integer maxConcurrentCapacity;

	@Column(nullable = false)
	private long sourceVersion;

	@Column(nullable = false)
	private LocalDateTime updatedAt;

	@Builder(access = AccessLevel.PACKAGE)
	private TempleGateJpaEntity(UUID templeUuid, String templeName, TempleGateStatus status, boolean statusChanging,
		Integer maxConcurrentCapacity, long sourceVersion, LocalDateTime updatedAt) {
		this.templeUuid = templeUuid;
		this.templeName = templeName;
		this.status = status;
		this.statusChanging = statusChanging;
		this.maxConcurrentCapacity = maxConcurrentCapacity;
		this.sourceVersion = sourceVersion;
		this.updatedAt = updatedAt;
	}
}
