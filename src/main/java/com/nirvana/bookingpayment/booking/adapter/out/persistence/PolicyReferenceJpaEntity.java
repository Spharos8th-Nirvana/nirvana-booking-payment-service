package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

// policyReferences 테이블 모양만 맡는다. updatedAt은 이벤트가 준 시각을 넣으므로 Auditing을 쓰지 않는다.
@Getter
@Entity
@Table(name = "policyReferences")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PolicyReferenceJpaEntity {

	@Id
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 36)
	private UUID templeUuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 36)
	private UUID policySetUuid;

	@Column(nullable = false)
	private int versionNo;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String rules;

	@Column(nullable = false)
	private long sourceVersion;

	@Column(nullable = false)
	private LocalDateTime updatedAt;

	@Builder(access = AccessLevel.PACKAGE)
	private PolicyReferenceJpaEntity(UUID templeUuid, UUID policySetUuid, int versionNo, String rules,
		long sourceVersion, LocalDateTime updatedAt) {
		this.templeUuid = templeUuid;
		this.policySetUuid = policySetUuid;
		this.versionNo = versionNo;
		this.rules = rules;
		this.sourceVersion = sourceVersion;
		this.updatedAt = updatedAt;
	}
}
