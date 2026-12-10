#!/usr/bin/env python3
"""전체 흐름 부하 테스트용 로컬 시드 SQL을 만든다. (로컬 loadtest-mysql 전용)

만드는 파일 (OUT_DIR):
  auth.sql     시험 사용자 USERS명 (nirvana_auth.userAccounts, ACTIVE)
  catalog.sql  사찰·환불 규정·프로그램·회차 (nirvana_temple, nirvana_program)
               + 예약 사본을 채울 outbox 이벤트(PENDING). 프로그램 서비스 발행기가 Kafka로 보낸다
  booking.sql  공통 필수 약관 1개 (nirvana_booking.bookingTerms. 예약이 직접 소유하는 데이터)

비밀번호 해시는 PASSWORD_HASH 환경변수로만 받는다(BCrypt). 파일에 평문 비밀번호를 쓰지 않는다.

  PASSWORD_HASH='$2a$10$...' USERS=20000 python3 generate-seed.py OUT_DIR
"""
import json
import os
import sys
import uuid
from datetime import date, datetime, timedelta, timezone

USERS = int(os.environ.get("USERS", "20000"))
TEMPLES = int(os.environ.get("TEMPLES", "20"))
PROGRAMS_PER_TEMPLE = int(os.environ.get("PROGRAMS_PER_TEMPLE", "5"))
SCHEDULES_PER_PROGRAM = int(os.environ.get("SCHEDULES_PER_PROGRAM", "5"))
CAPACITY = int(os.environ.get("CAPACITY", "100000"))
PASSWORD_HASH = os.environ.get("PASSWORD_HASH")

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
        sys.exit("사용법: PASSWORD_HASH=... python3 generate-seed.py OUT_DIR")
    if not PASSWORD_HASH or not PASSWORD_HASH.startswith("$2"):
        sys.exit("PASSWORD_HASH 환경변수(BCrypt 해시)가 필요합니다.")
    out_dir = sys.argv[1]
    os.makedirs(out_dir, exist_ok=True)
    for name, body in (("auth.sql", auth_sql()), ("catalog.sql", catalog_sql()), ("booking.sql", booking_sql())):
        with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
            f.write("SET NAMES utf8mb4;\n" + body)
    print(f"users={USERS} temples={TEMPLES} programs={TEMPLES * PROGRAMS_PER_TEMPLE}"
          f" schedules={TEMPLES * PROGRAMS_PER_TEMPLE * SCHEDULES_PER_PROGRAM} -> {out_dir}")


if __name__ == "__main__":
    main()
