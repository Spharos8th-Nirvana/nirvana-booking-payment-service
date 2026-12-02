package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.bookingpayment.booking.domain.model.BookingTermsCode;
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

// bookingTerms 테이블 모양만 맡는다. 규칙은 도메인 BookingTerms에 있다.
@Getter
@Entity
@Table(name = "bookingTerms")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookingTermsJpaEntity extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID uuid;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(updatable = false, length = 36)
	private UUID programUuid;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private BookingTermsCode code;

	@Column(nullable = false, length = 100)
	private String title;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String content;

	@Column(nullable = false, length = 20)
	private String version;

	@Column(nullable = false)
	private boolean required;

	@Column(nullable = false)
	private boolean active;

	private LocalDateTime effectiveAt;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID createdBy;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 36)
	private UUID updatedBy;

	@Builder(access = AccessLevel.PACKAGE)
	private BookingTermsJpaEntity(Long id, UUID uuid, UUID programUuid, BookingTermsCode code, String title,
		String content, String version, boolean required, boolean active, LocalDateTime effectiveAt, UUID createdBy,
		UUID updatedBy) {
		this.id = id;
		this.uuid = uuid;
		this.programUuid = programUuid;
		this.code = code;
		this.title = title;
		this.content = content;
		this.version = version;
		this.required = required;
		this.active = active;
		this.effectiveAt = effectiveAt;
		this.createdBy = createdBy;
		this.updatedBy = updatedBy;
	}
}
