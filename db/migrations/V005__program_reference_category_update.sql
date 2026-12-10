-- 프로그램 체험 유형(category) 5개 교체를 프로그램 사본에 반영한다. (#159, BK-07)
-- 운영·개발 DB에는 2026-12-10 적용됨(다른 담당자). 로컬 DB만 필요할 때 실행한다.
-- 옛 → 새: OVERNIGHT·DAY → TEMPLE_STAY, REST → MINDFULNESS, EXPERIENCE → OTHER
-- 적용 순서: 1단계(옛+새로 넓힘 → 값 이전) → 확인 쿼리로 옛 값 0건 확인 → 2단계(새 값만 남김)
-- 확인 쿼리: SELECT category, COUNT(*) FROM nirvana_booking.programReferences GROUP BY category;

-- 1단계: ENUM을 옛 값 + 새 값으로 넓히고 옛 값을 새 값으로 바꾼다.
ALTER TABLE nirvana_booking.programReferences
  MODIFY `category` ENUM('OVERNIGHT', 'DAY', 'EXPERIENCE', 'REST',
    'TEMPLE_STAY', 'TEMPLE_FOOD', 'MINDFULNESS', 'SEON_MUDO', 'OTHER') NOT NULL;

UPDATE nirvana_booking.programReferences
SET `category` = CASE `category`
  WHEN 'OVERNIGHT' THEN 'TEMPLE_STAY'
  WHEN 'DAY' THEN 'TEMPLE_STAY'
  WHEN 'REST' THEN 'MINDFULNESS'
  WHEN 'EXPERIENCE' THEN 'OTHER'
END
WHERE `category` IN ('OVERNIGHT', 'DAY', 'EXPERIENCE', 'REST');

-- 2단계: 옛 값이 0건인 것을 확인한 뒤 새 값 5개만 남긴다.
ALTER TABLE nirvana_booking.programReferences
  MODIFY `category` ENUM('TEMPLE_STAY', 'TEMPLE_FOOD', 'MINDFULNESS', 'SEON_MUDO', 'OTHER') NOT NULL;
