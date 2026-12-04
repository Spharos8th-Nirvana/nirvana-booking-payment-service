package com.nirvana.bookingpayment.booking.domain.model;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.nirvana.bookingpayment.global.exception.BusinessException;
import com.nirvana.bookingpayment.global.exception.ErrorCode;

import lombok.Builder;
import lombok.Getter;

// 예약 약관. 필수 약관 동의 확인과 적용 시작 뒤 수정 금지 규칙을 가진다. (BK-05, BK-33)
// programUuid가 NULL이면 모든 프로그램에 쓰는 공통 약관이다.
@Getter
public class BookingTerms {

	private static final boolean INITIAL_ACTIVE = true;
	// 같은 코드면 프로그램 약관이 공통 약관보다 먼저, 그다음 적용 시작이 늦은(최신) 약관이 먼저다.
	private static final Comparator<BookingTerms> CURRENT_FIRST = Comparator
		.comparing(BookingTerms::isCommon)
		.thenComparing(BookingTerms::getEffectiveAt, Comparator.reverseOrder())
		.thenComparing(BookingTerms::getId, Comparator.reverseOrder());

	private final Long id;
	private final UUID uuid;
	private final UUID programUuid;
	private BookingTermsCode code;
	private String title;
	private String content;
	private String version;
	private boolean required;
	private final boolean active;
	private LocalDateTime effectiveAt;
	private final UUID createdBy;
	private UUID updatedBy;

	// 저장된 값으로 되살릴 때 쓴다. 새 약관은 create()로 만든다.
	@Builder
	private BookingTerms(Long id, UUID uuid, UUID programUuid, BookingTermsCode code, String title, String content,
		String version, boolean required, boolean active, LocalDateTime effectiveAt, UUID createdBy, UUID updatedBy) {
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

	// 관리자가 약관을 등록한다. 처음에는 활성이고 등록자가 마지막 수정자다. (BK-33)
	public static BookingTerms create(UUID programUuid, BookingTermsCode code, String title, String content,
		String version, boolean required, LocalDateTime effectiveAt, UUID createdBy, LocalDateTime now) {
		validateFutureEffectiveAt(effectiveAt, now);
		return new BookingTerms(null, UUID.randomUUID(), programUuid, code, title, content, version, required,
			INITIAL_ACTIVE, effectiveAt, createdBy, createdBy);
	}

	// 적용 시작 전에만 내용을 바꾼다. (BK-33)
	public void update(BookingTermsCode code, String title, String content, String version, boolean required,
		LocalDateTime effectiveAt, UUID updatedBy, LocalDateTime now) {
		validateModifiable(now);
		validateFutureEffectiveAt(effectiveAt, now);
		this.code = code;
		this.title = title;
		this.content = content;
		this.version = version;
		this.required = required;
		this.effectiveAt = effectiveAt;
		this.updatedBy = updatedBy;
	}

	// 이미 지난 시각부터 적용된 것으로 만들 수 없게 적용 시작은 지금보다 뒤여야 한다. NULL은 초안이다. (BK-33)
	private static void validateFutureEffectiveAt(LocalDateTime effectiveAt, LocalDateTime now) {
		if (effectiveAt != null && !effectiveAt.isAfter(now)) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED);
		}
	}

	// 적용 시작 시각(effectiveAt)부터는 수정할 수 없다. 시작 시각이 없으면 아직 적용 전이다. (BK-33)
	public void validateModifiable(LocalDateTime now) {
		if (effectiveAt != null && !now.isBefore(effectiveAt)) {
			throw new BusinessException(ErrorCode.TERMS_NOT_MODIFIABLE);
		}
	}

	// 활성이고 적용 시작 시각이 지났으면 적용 중이다. 시작 시각이 없으면 초안이다. (BK-05)
	public boolean isInEffect(LocalDateTime now) {
		return active && effectiveAt != null && !effectiveAt.isAfter(now);
	}

	// 활성 약관 중 적용 중인 것을 항목 코드마다 1개씩 고른다. (BK-05)
	public static List<BookingTerms> selectCurrent(List<BookingTerms> activeTerms, LocalDateTime now) {
		Map<BookingTermsCode, BookingTerms> currentByCode = new EnumMap<>(BookingTermsCode.class);
		activeTerms.stream()
			.filter(terms -> terms.isInEffect(now))
			.sorted(CURRENT_FIRST)
			.forEach(terms -> currentByCode.putIfAbsent(terms.getCode(), terms));
		return List.copyOf(currentByCode.values());
	}

	// 적용 중인 필수 약관에 모두 동의해야 하고, 적용 중이 아닌 약관에는 동의할 수 없다. (BK-05, BK-07)
	public static void validateAgreements(List<BookingTerms> currentTerms, Collection<UUID> agreedTermsUuids) {
		currentTerms.forEach(terms -> terms.validateAgreed(agreedTermsUuids.contains(terms.getUuid())));
		Set<UUID> currentUuids = currentTerms.stream().map(BookingTerms::getUuid).collect(Collectors.toSet());
		if (!currentUuids.containsAll(agreedTermsUuids)) {
			throw new BusinessException(ErrorCode.TERMS_NOT_FOUND);
		}
	}

	public boolean isCommon() {
		return programUuid == null;
	}

	// 필수 약관에 동의하지 않으면 예약 신청을 거절한다. (BK-05, BK-07)
	public void validateAgreed(boolean agreed) {
		if (required && !agreed) {
			throw new BusinessException(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
		}
	}
}
