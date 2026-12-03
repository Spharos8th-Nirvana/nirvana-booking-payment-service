package com.nirvana.bookingpayment.booking.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingTermsJpaRepository extends JpaRepository<BookingTermsJpaEntity, Long> {

	// 다건 조회: 활성 약관 중 공통 약관과 해당 프로그램 약관을 읽는다. 사용자 약관 조회에서 쓴다.
	@Query("""
		select t from BookingTermsJpaEntity t
		where t.active = true and (t.programUuid is null or t.programUuid = :programUuid)
		""")
	List<BookingTermsJpaEntity> findActiveForProgram(@Param("programUuid") UUID programUuid);

	// 단건 조회: UUID로 약관을 찾는다. 관리자 수정에서 쓴다.
	Optional<BookingTermsJpaEntity> findByUuid(UUID uuid);
}
