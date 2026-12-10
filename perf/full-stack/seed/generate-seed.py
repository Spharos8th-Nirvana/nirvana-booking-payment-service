#!/usr/bin/env python3
"""전체 흐름 부하 테스트용 로컬 시드 SQL을 만든다. (로컬 loadtest-mysql 전용)

만드는 파일 (OUT_DIR):
  auth.sql     시험 사용자 USERS명 (nirvana_auth.userAccounts, ACTIVE)
  catalog.sql  사찰·환불 규정·프로그램·회차 (nirvana_temple, nirvana_program)
               + 예약 사본을 채울 outbox 이벤트(PENDING). 프로그램 서비스 발행기가 Kafka로 보낸다
  booking.sql  공통 필수 약관 1개 (nirvana_booking.bookingTerms. 예약이 직접 소유하는 데이터)

SEED_SCALE=large (조회 전용 측정)면 아래 두 파일만 만든다. outbox 이벤트는 만들지 않는다(README "조회 전용 측정").
  catalog-large.sql  사찰 LARGE_TEMPLES(1,000)·프로그램 약 10,000·회차 약 100,000. 지역·유형·이름·판매 상태를 섞는다
  drop-large.sql     위 데이터 삭제 (전체 흐름 측정 전에 지운다)

비밀번호 해시는 PASSWORD_HASH 환경변수로만 받는다(BCrypt). 파일에 평문 비밀번호를 쓰지 않는다.

  PASSWORD_HASH='$2a$10$...' USERS=20000 python3 generate-seed.py OUT_DIR
  SEED_SCALE=large python3 generate-seed.py OUT_DIR
"""
import json
import os
import random
import sys
import uuid
from datetime import date, datetime, timedelta, timezone

USERS = int(os.environ.get("USERS", "20000"))
TEMPLES = int(os.environ.get("TEMPLES", "20"))
PROGRAMS_PER_TEMPLE = int(os.environ.get("PROGRAMS_PER_TEMPLE", "5"))
SCHEDULES_PER_PROGRAM = int(os.environ.get("SCHEDULES_PER_PROGRAM", "5"))
CAPACITY = int(os.environ.get("CAPACITY", "100000"))
PASSWORD_HASH = os.environ.get("PASSWORD_HASH")
SEED_SCALE = os.environ.get("SEED_SCALE", "small")
LARGE_TEMPLES = int(os.environ.get("LARGE_TEMPLES", "1000"))
LARGE_PROGRAMS_PER_TEMPLE = int(os.environ.get("LARGE_PROGRAMS_PER_TEMPLE", "10"))
LARGE_SCHEDULES_PER_PROGRAM = int(os.environ.get("LARGE_SCHEDULES_PER_PROGRAM", "10"))

OPERATOR = "0f000000-0000-4000-8000-000000000001"
TERMS_UUID = "0e000000-0000-4000-8000-000000000001"
REGIONS = ["11", "26", "27", "28", "29", "30", "31", "36", "41", "43", "44", "46", "47", "48", "50", "51", "52"]
CATEGORIES = ["TEMPLE_STAY", "TEMPLE_FOOD", "MINDFULNESS", "SEON_MUDO", "OTHER"]
RULES = [{"deadlineDaysBefore": 7, "refundRate": 100}, {"deadlineDaysBefore": 3, "refundRate": 50}]


def temple_uuid(t):
    return f"0a000000-0000-4000-8000-{t:012d}"


def policy_uuid(t):
    return f"0b000000-0000-4000-8000-{t:012d}"


def program_uuid(t, p):
    return f"0c000000-0000-4000-8000-{t:06d}{p:06d}"


def schedule_uuid(t, p, s):
    return f"0d000000-0000-4000-{s:04d}-{t:06d}{p:06d}"


def user_uuid(i):
    return f"01000000-0000-4000-8000-{i:012d}"


def user_email(i):
    return f"loadtest-{i:05d}@loadtest.local"


def q(value):
    if value is None:
        return "NULL"
    if isinstance(value, bool):
        return "1" if value else "0"
    if isinstance(value, (int, float)):
        return str(value)
    return "'" + str(value).replace("\\", "\\\\").replace("'", "''") + "'"


def envelope(event_type, payload):
    return json.dumps({
        "eventId": str(uuid.uuid4()),
        "eventType": event_type,
        "schemaVersion": 1,
        "occurredAt": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"),
        "producer": "program-temple-service",
        "traceparent": None,
        "payload": payload,
    }, ensure_ascii=False)


def outbox_row(schema, aggregate_type, aggregate_uuid, event_type, payload):
    message = json.loads(envelope(event_type, payload))
    return (f"INSERT INTO {schema}.outboxEvents (eventId, aggregateType, aggregateUuid, eventType, payload, status,"
            f" attemptCount, nextAttemptAt, createdAt) VALUES ({q(message['eventId'])}, {q(aggregate_type)},"
            f" {q(aggregate_uuid)}, {q(event_type)}, {q(json.dumps(message, ensure_ascii=False))}, 'PENDING', 0,"
            f" UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));")


def auth_sql():
    lines = ["-- 시험 사용자. 로컬 loadtest-mysql 전용", "DELETE FROM nirvana_auth.userAccounts WHERE email LIKE 'loadtest-%@loadtest.local';"]
    batch = []
    for i in range(1, USERS + 1):
        gender = "MALE" if i % 2 else "FEMALE"
        batch.append(f"({q(user_uuid(i))}, {q(user_email(i))}, {q(PASSWORD_HASH)}, {q(f'0109{i:07d}')}, {q(gender)},"
                     f" 'GENERAL', 'ACTIVE', UTC_TIMESTAMP())")
        if len(batch) == 1000 or i == USERS:
            lines.append("INSERT INTO nirvana_auth.userAccounts (uuid, email, password, phone, gender, signupType, status,"
                         " requiredTermsAgreedAt) VALUES\n" + ",\n".join(batch) + ";")
            batch = []
    return "\n".join(lines) + "\n"


def catalog_sql():
    today = date.today()
    out = ["-- 사찰·프로그램·회차 + 예약 사본용 outbox 이벤트. 로컬 loadtest-mysql 전용",
           "DELETE FROM nirvana_program.programSchedules WHERE uuid LIKE '0d000000-%';",
           "DELETE FROM nirvana_program.programs WHERE uuid LIKE '0c000000-%';",
           "DELETE FROM nirvana_program.templeGates WHERE templeUuid LIKE '0a000000-%';",
           "UPDATE nirvana_temple.temples SET activePolicySetUuid = NULL WHERE uuid LIKE '0a000000-%';",
           "DELETE r FROM nirvana_temple.cancellationPolicyRules r JOIN nirvana_temple.cancellationPolicySets s"
           " ON s.id = r.policySetId WHERE s.uuid LIKE '0b000000-%';",
           "DELETE FROM nirvana_temple.cancellationPolicySets WHERE uuid LIKE '0b000000-%';",
           "DELETE FROM nirvana_temple.temples WHERE uuid LIKE '0a000000-%';"]
    for t in range(1, TEMPLES + 1):
        tu, name, region = temple_uuid(t), f"부하시험사 {t:02d}", REGIONS[t % len(REGIONS)]
        out.append(f"INSERT INTO nirvana_temple.temples (uuid, name, region, postalCode, address, addressDetail, contactNumber,"
                   f" introduction, facilities, status, statusChanging, maxConcurrentCapacity, activePolicySetUuid, businessApprovalRequestUuid, createdBy,"
                   f" updatedBy, version) VALUES ({q(tu)}, {q(name)}, {q(region)}, '03144', '서울특별시 종로구 시험로 {t}',"
                   f" '안내소', '02-000-{t:04d}', '부하 테스트용 사찰입니다.', '명상실, 공양간', 'ACTIVE', 0, {CAPACITY},"
                   f" {q(policy_uuid(t))}, {q(f'09000000-0000-4000-8000-{t:012d}')}, {q(OPERATOR)}, {q(OPERATOR)}, 1);")
        out.append(f"INSERT INTO nirvana_temple.cancellationPolicySets (uuid, templeId, versionNo, active, createdBy)"
                   f" SELECT {q(policy_uuid(t))}, id, 1, 1, {q(OPERATOR)} FROM nirvana_temple.temples WHERE uuid = {q(tu)};")
        for rule in RULES:
            out.append(f"INSERT INTO nirvana_temple.cancellationPolicyRules (policySetId, deadlineDaysBefore, refundRate)"
                       f" SELECT id, {rule['deadlineDaysBefore']}, {rule['refundRate']} FROM nirvana_temple.cancellationPolicySets"
                       f" WHERE uuid = {q(policy_uuid(t))};")
        out.append(f"INSERT INTO nirvana_program.templeGates (templeUuid, templeName, status, statusChanging, maxConcurrentCapacity,"
                   f" sourceVersion) VALUES ({q(tu)}, {q(name)}, 'ACTIVE', 0, {CAPACITY}, 1);")
        out.append(outbox_row("nirvana_temple", "TEMPLE", tu, "TempleUpserted", {
            "templeUuid": tu, "ownerOperatorUuid": OPERATOR, "name": name, "regionCode": region,
            "status": "ACTIVE", "statusChanging": False, "maxConcurrentCapacity": CAPACITY, "sourceVersion": 1}))
        out.append(outbox_row("nirvana_temple", "CANCELLATION_POLICY", policy_uuid(t), "CancellationPolicyActivated", {
            "templeUuid": tu, "policySetUuid": policy_uuid(t), "versionNo": 1, "rules": RULES}))
        for p in range(1, PROGRAMS_PER_TEMPLE + 1):
            pu = program_uuid(t, p)
            category = CATEGORIES[(t + p) % len(CATEGORIES)]
            pname = f"부하시험사 {t:02d} 프로그램 {p}"
            adult, youth = 30000 + p * 10000, 20000 + p * 5000
            out.append(f"INSERT INTO nirvana_program.programs (uuid, templeUuid, name, category, description, summary, adultPrice,"
                       f" youthPrice, nights, dietType, languageSupport, status, adminSuspended, openedAt, intensity, startDate,"
                       f" rules, preparation, createdBy, updatedBy, version) VALUES ({q(pu)}, {q(tu)}, {q(pname)}, {q(category)},"
                       f" '부하 테스트용 프로그램 설명입니다.', '부하 테스트용 요약', {adult}, {youth}, 1, '사찰음식', 0, 'ACTIVE', 0,"
                       f" UTC_TIMESTAMP(), '중', {q(today.isoformat())}, '사찰 예절을 지켜 주세요.', '편한 옷', {q(OPERATOR)},"
                       f" {q(OPERATOR)}, 1);")
            out.append(outbox_row("nirvana_program", "PROGRAM", pu, "ProgramUpserted", {
                "programUuid": pu, "templeUuid": tu, "templeName": name, "name": pname, "category": category,
                "adultPrice": adult, "youthPrice": youth, "status": "ACTIVE", "adminSuspended": False, "sourceVersion": 1}))
            for s in range(1, SCHEDULES_PER_PROGRAM + 1):
                su = schedule_uuid(t, p, s)
                start = today + timedelta(days=30 + s * 7 + p)
                end = start + timedelta(days=1)
                out.append(f"INSERT INTO nirvana_program.programSchedules (uuid, programId, operationStartDate, operationEndDate,"
                           f" startTime, endTime, maxCapacity, status, saleVersion, slotLock, createdBy, updatedBy)"
                           f" SELECT {q(su)}, id, {q(start.isoformat())}, {q(end.isoformat())}, '14:00:00', '11:00:00', {CAPACITY},"
                           f" 'ACTIVE', 1, {q(start.isoformat() + 'T14:00:00')}, {q(OPERATOR)}, {q(OPERATOR)} FROM nirvana_program.programs WHERE uuid = {q(pu)};")
                out.append(outbox_row("nirvana_program", "SCHEDULE", su, "ScheduleCreated", {
                    "scheduleUuid": su, "programUuid": pu, "templeUuid": tu, "startDate": start.isoformat(),
                    "endDate": end.isoformat(), "capacity": CAPACITY, "bookable": True, "saleVersion": 1}))
    return "\n".join(out) + "\n"


# ── 조회 전용 측정용 큰 카탈로그 (SEED_SCALE=large) ──────────────────────
# UUID 앞자리 1a(사찰)·1b(환불 규정)·1c(프로그램)·1d(회차)·1f(운영자)로 작은 시드(0a~0d)와 나눈다.
# 예약 사본을 채울 outbox 이벤트는 만들지 않는다. 그래서 이 프로그램은 예약할 수 없다(조회 전용).
REGION_WEIGHTS = {"11": 5, "26": 3, "27": 3, "28": 2, "29": 2, "30": 2, "31": 1, "36": 1, "41": 8, "43": 6, "44": 7,
                  "46": 10, "47": 14, "48": 11, "50": 3, "51": 10, "52": 8}
REGION_NAMES = {"11": "서울특별시", "26": "부산광역시", "27": "대구광역시", "28": "인천광역시", "29": "광주광역시",
                "30": "대전광역시", "31": "울산광역시", "36": "세종특별자치시", "41": "경기도", "43": "충청북도",
                "44": "충청남도", "46": "전라남도", "47": "경상북도", "48": "경상남도", "50": "제주특별자치도",
                "51": "강원특별자치도", "52": "전북특별자치도"}
MOUNTAINS = ["지리산", "설악산", "오대산", "속리산", "가야산", "계룡산", "덕유산", "한라산", "내장산", "월출산", "소백산",
             "태백산", "치악산", "팔공산", "금정산", "두륜산", "조계산", "천등산", "운악산", "금강산"]
TEMPLE_ROOTS = ["봉은", "해인", "불국", "송광", "통도", "법주", "화엄", "백양", "수덕", "월정", "신흥", "금산", "선운", "대흥",
                "운문", "직지", "범어", "용주", "마곡", "내소", "부석", "청량", "도솔", "관음", "보리", "정혜", "무량", "천은",
                "미황", "성불", "연화", "은해", "동화", "쌍계", "향일", "낙산", "구인", "갑", "봉선", "흥국"]
TEMPLE_SUFFIXES = ["사", "사", "사", "암", "선원", "정사"]
TEMPLE_STATUS_WEIGHTS = {"ACTIVE": 80, "INACTIVE": 10, "PREPARING": 5, "CLOSED": 5}
CATEGORY_WEIGHTS = {"TEMPLE_STAY": 40, "TEMPLE_FOOD": 20, "MINDFULNESS": 20, "SEON_MUDO": 5, "OTHER": 15}
THEMES = {
    "TEMPLE_STAY": ["휴식형 템플스테이", "체험형 템플스테이", "1박 2일 산사 체험", "주말 템플스테이", "새벽 예불 체험"],
    "TEMPLE_FOOD": ["사찰음식 만들기", "발우공양 체험", "장 담그기", "제철 나물 공양"],
    "MINDFULNESS": ["걷기 명상", "차 명상", "108배 수행", "싱잉볼 명상", "좌선 입문"],
    "SEON_MUDO": ["선무도 입문", "선무도 수련회"],
    "OTHER": ["연등 만들기", "단주 만들기", "사경 체험", "탁본 체험"],
}
SEASONS = ["", "", "봄 ", "여름 ", "가을 ", "겨울 ", "가족 ", "외국인 "]
SCHEDULE_STATUS_WEIGHTS = {"ACTIVE": 85, "SUSPENDED": 10, "INACTIVE": 5}
LARGE_BATCH = 1000


def pick(rng, weights):
    return rng.choices(list(weights), weights=list(weights.values()))[0]


def large_drop_sql():
    return "\n".join([
        "-- 조회 전용 큰 카탈로그 삭제 (1a/1b/1c/1d). 로컬 loadtest-mysql 전용",
        "DELETE s FROM nirvana_program.programSchedules s JOIN nirvana_program.programs p ON p.id = s.programId"
        " WHERE p.uuid LIKE '1c000000-%';",
        "DELETE FROM nirvana_program.programs WHERE uuid LIKE '1c000000-%';",
        "DELETE FROM nirvana_program.templeGates WHERE templeUuid LIKE '1a000000-%';",
        "UPDATE nirvana_temple.temples SET activePolicySetUuid = NULL WHERE uuid LIKE '1a000000-%';",
        "DELETE r FROM nirvana_temple.cancellationPolicyRules r JOIN nirvana_temple.cancellationPolicySets s"
        " ON s.id = r.policySetId WHERE s.uuid LIKE '1b000000-%';",
        "DELETE FROM nirvana_temple.cancellationPolicySets WHERE uuid LIKE '1b000000-%';",
        "DELETE FROM nirvana_temple.temples WHERE uuid LIKE '1a000000-%';",
    ]) + "\n"


def flush(out, head, rows, tail=""):
    if rows:
        out.append(head + "\n" + ",\n".join(rows) + tail + ";")
        rows.clear()


def large_catalog_sql():
    rng = random.Random(166)
    today = date.today()
    out = [large_drop_sql(), "SET unique_checks = 0;"]
    temple_head = ("INSERT INTO nirvana_temple.temples (uuid, name, region, postalCode, address, addressDetail, contactNumber,"
                   " introduction, facilities, status, statusChanging, maxConcurrentCapacity, activePolicySetUuid,"
                   " businessApprovalRequestUuid, createdBy, updatedBy, version) VALUES")
    program_head = ("INSERT INTO nirvana_program.programs (uuid, templeUuid, name, category, description, summary, adultPrice,"
                    " youthPrice, nights, dietType, languageSupport, status, adminSuspended, openedAt, intensity, startDate,"
                    " endDate, rules, preparation, createdBy, updatedBy, version) VALUES")
    # 회차는 programId(자동 증가)가 필요해 VALUES 표를 프로그램 UUID로 이어 붙인다
    schedule_head = ("INSERT INTO nirvana_program.programSchedules (uuid, programId, operationStartDate, operationEndDate,"
                     " startTime, endTime, maxCapacity, status, saleVersion, slotLock, createdBy, updatedBy)"
                     " SELECT v.su, p.id, v.sd, v.ed, v.st, v.et, v.cap, v.status, 1, v.slot, v.op, v.op FROM (VALUES")
    schedule_tail = (") AS v(su, pu, sd, ed, st, et, cap, status, slot, op)"
                     " JOIN nirvana_program.programs p ON p.uuid = v.pu")
    temples, programs, schedules = [], [], []
    program_no = schedule_no = 0
    for t in range(1, LARGE_TEMPLES + 1):
        tu = f"1a000000-0000-4000-8000-{t:012d}"
        operator = f"1f000000-0000-4000-8000-{t:012d}"
        region = pick(rng, REGION_WEIGHTS)
        name = f"{rng.choice(MOUNTAINS)} {rng.choice(TEMPLE_ROOTS)}{rng.choice(TEMPLE_SUFFIXES)}"
        temples.append(f"({q(tu)}, {q(name)}, {q(region)}, '{rng.randint(10000, 63999)}',"
                       f" {q(f'{REGION_NAMES[region]} 산사로 {rng.randint(1, 999)}')}, '종무소', '0{rng.randint(2, 64)}-{rng.randint(100, 999)}-{t % 10000:04d}',"
                       f" {q(f'{name}의 수행 도량 소개입니다. 조회 부하 테스트용 데이터입니다.')}, '명상실, 공양간, 주차장',"
                       f" {q(pick(rng, TEMPLE_STATUS_WEIGHTS))}, 0, {rng.choice([30, 50, 80, 120])},"
                       f" {q(f'1b000000-0000-4000-8000-{t:012d}')}, {q(f'19000000-0000-4000-8000-{t:012d}')},"
                       f" {q(operator)}, {q(operator)}, 1)")
        short = name.split(" ")[1]
        for _ in range(rng.randint(LARGE_PROGRAMS_PER_TEMPLE // 2, LARGE_PROGRAMS_PER_TEMPLE * 3 // 2)):
            program_no += 1
            pu = f"1c000000-0000-4000-8000-{program_no:012d}"
            category = pick(rng, CATEGORY_WEIGHTS)
            nights = 1 if category == "TEMPLE_STAY" else rng.choice([0, 0, 0, 1])
            adult = rng.randint(2, 40) * 5000
            started = today - timedelta(days=rng.randint(0, 120))
            ended = (today - timedelta(days=rng.randint(1, 30))).isoformat() if rng.random() < 0.05 else None
            pname = f"{short} {rng.choice(SEASONS)}{rng.choice(THEMES[category])}"
            status = "ACTIVE" if rng.random() < 0.85 else "SUSPENDED"
            programs.append(f"({q(pu)}, {q(tu)}, {q(pname)}, {q(category)}, {q(f'{pname} 프로그램입니다. 조회 부하 테스트용 설명입니다.')},"
                            f" {q(pname + ' 요약')}, {adult}, {adult * 7 // 10}, {nights}, '사찰음식', {q(rng.random() < 0.2)},"
                            f" {q(status)}, {q(rng.random() < 0.03)}, UTC_TIMESTAMP(), {q(rng.choice(['하', '중', '상']))},"
                            f" {q(started.isoformat())}, {q(ended)}, '사찰 예절을 지켜 주세요.', '편한 옷', {q(operator)}, {q(operator)}, 1)")
            first = today + timedelta(days=rng.randint(-30, 60))
            start_time = rng.choice(["09:00:00", "14:00:00", "15:00:00"])
            for k in range(LARGE_SCHEDULES_PER_PROGRAM):
                schedule_no += 1
                start = first + timedelta(days=7 * k)
                end = start + timedelta(days=nights)
                schedules.append(f"ROW({q(f'1d000000-0000-4000-8000-{schedule_no:012d}')}, {q(pu)}, {q(start.isoformat())},"
                                 f" {q(end.isoformat())}, {q(start_time)}, {q('11:00:00' if nights else '17:00:00')},"
                                 f" {rng.choice([10, 20, 30, 40])}, {q(pick(rng, SCHEDULE_STATUS_WEIGHTS))},"
                                 f" {q(start.isoformat() + 'T' + start_time)}, {q(operator)})")
            if len(programs) >= LARGE_BATCH:
                flush(out, program_head, programs)
            if len(schedules) >= LARGE_BATCH:
                flush(out, temple_head, temples)
                flush(out, program_head, programs)
                flush(out, schedule_head, schedules, schedule_tail)
        if len(temples) >= LARGE_BATCH:
            flush(out, temple_head, temples)
    flush(out, temple_head, temples)
    flush(out, program_head, programs)
    flush(out, schedule_head, schedules, schedule_tail)
    out += [
        "INSERT INTO nirvana_temple.cancellationPolicySets (uuid, templeId, versionNo, active, createdBy)"
        " SELECT CONCAT('1b000000-0000-4000-8000-', RIGHT(uuid, 12)), id, 1, 1, createdBy FROM nirvana_temple.temples"
        " WHERE uuid LIKE '1a000000-%';",
        "INSERT INTO nirvana_temple.cancellationPolicyRules (policySetId, deadlineDaysBefore, refundRate)"
        " SELECT id, 7, 100 FROM nirvana_temple.cancellationPolicySets WHERE uuid LIKE '1b000000-%'"
        " UNION ALL SELECT id, 3, 50 FROM nirvana_temple.cancellationPolicySets WHERE uuid LIKE '1b000000-%';",
        "INSERT INTO nirvana_program.templeGates (templeUuid, templeName, status, statusChanging, maxConcurrentCapacity,"
        " sourceVersion) SELECT uuid, name, status, 0, maxConcurrentCapacity, 1 FROM nirvana_temple.temples"
        " WHERE uuid LIKE '1a000000-%';",
        "SET unique_checks = 1;",
        "ANALYZE TABLE nirvana_temple.temples, nirvana_program.programs, nirvana_program.programSchedules;",
    ]
    return "\n".join(out) + "\n", program_no, schedule_no


def booking_sql():
    return f"""-- 공통 필수 약관 (예약 소유 데이터). 로컬 loadtest-mysql 전용
DELETE FROM nirvana_booking.bookingTerms WHERE uuid = {q(TERMS_UUID)};
INSERT INTO nirvana_booking.bookingTerms (uuid, programUuid, code, title, content, version, required, active, effectiveAt,
  createdBy, updatedBy)
VALUES ({q(TERMS_UUID)}, NULL, 'PRIVACY_REQUIRED', '개인정보 수집·이용 동의 (필수)', '부하 테스트용 약관 본문입니다.', '1.0',
  TRUE, TRUE, UTC_TIMESTAMP() - INTERVAL 1 DAY, {q(OPERATOR)}, {q(OPERATOR)});
"""


def main():
    if len(sys.argv) != 2:
        sys.exit("사용법: PASSWORD_HASH=... python3 generate-seed.py OUT_DIR  (큰 카탈로그: SEED_SCALE=large)")
    out_dir = sys.argv[1]
    os.makedirs(out_dir, exist_ok=True)
    if SEED_SCALE == "large":
        body, programs, schedules = large_catalog_sql()
        for name, text in (("catalog-large.sql", body), ("drop-large.sql", large_drop_sql())):
            with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
                f.write("SET NAMES utf8mb4;\n" + text)
        print(f"large temples={LARGE_TEMPLES} programs={programs} schedules={schedules} -> {out_dir}")
        return
    if not PASSWORD_HASH or not PASSWORD_HASH.startswith("$2"):
        sys.exit("PASSWORD_HASH 환경변수(BCrypt 해시)가 필요합니다.")
    for name, body in (("auth.sql", auth_sql()), ("catalog.sql", catalog_sql()), ("booking.sql", booking_sql())):
        with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
            f.write("SET NAMES utf8mb4;\n" + body)
    print(f"users={USERS} temples={TEMPLES} programs={TEMPLES * PROGRAMS_PER_TEMPLE}"
          f" schedules={TEMPLES * PROGRAMS_PER_TEMPLE * SCHEDULES_PER_PROGRAM} -> {out_dir}")

if __name__ == "__main__":
    main()
