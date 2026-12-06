// 예약 신청(POST /api/v1/bookings) 부하 테스트. 서로 다른 사용자가 같은 회차에 한 번씩 신청한다. (BK-07)
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8083';
const INTERNAL_TOKEN = __ENV.INTERNAL_TOKEN;
const USERS = Number(__ENV.USERS || 1000);
// burst: 사용자 수만큼 VU를 띄워 한 번에 보낸다. shared: VUS개 VU가 USERS건을 나눠 최대한 빨리 보낸다.
const MODE = __ENV.MODE || 'burst';
const VUS = Number(__ENV.VUS || USERS);
const PROGRAM_UUID = __ENV.PROGRAM_UUID || '22222222-0000-0000-0000-000000000001';
const SCHEDULE_UUID = __ENV.SCHEDULE_UUID || '44444444-0000-0000-0000-000000000080';
const TERMS_UUID = __ENV.TERMS_UUID || '55555555-0000-0000-0000-000000000001';
const REQUEST_TIMEOUT = __ENV.REQUEST_TIMEOUT || '60s';
const CAPACITY = Number(__ENV.CAPACITY || 1);

if (!INTERNAL_TOKEN) {
	throw new Error('INTERNAL_TOKEN 환경변수가 필요합니다. 앱의 INTERNAL_TOKEN_SECRET과 같은 값을 넣어주세요.');
}

const created = new Counter('booking_created');
const seatsInsufficient = new Counter('booking_seats_insufficient');
const otherClientError = new Counter('booking_other_4xx');
const serverError = new Counter('booking_5xx');
const transportError = new Counter('booking_transport_error');

const scenarios = {
	burst: {
		executor: 'per-vu-iterations',
		vus: USERS,
		iterations: 1,
		maxDuration: '10m',
	},
	shared: {
		executor: 'shared-iterations',
		vus: VUS,
		iterations: USERS,
		maxDuration: '10m',
	},
};

export const options = {
	scenarios: { place: scenarios[MODE] },
	summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
	// 성공이 정원을 넘으면 실패로 표시한다.
	thresholds: { booking_created: [`count<=${CAPACITY}`] },
	setupTimeout: '60s',
};

// 좌석 부족(409)은 정상 결과라 http_req_failed에서 뺀다.
http.setResponseCallback(http.expectedStatuses(201, 409));

// 실행마다 사용자 UUID 앞자리를 바꿔 이전 실행의 멱등키와 겹치지 않게 한다.
export function setup() {
	const runId = (__ENV.RUN_ID || Date.now().toString(16)).slice(-8).padStart(8, '0');
	if (!/^[0-9a-f]{8}$/.test(runId)) {
		throw new Error('RUN_ID는 16진수 8자리 이하여야 합니다.');
	}
	return { runId };
}

export default function (data) {
	const index = exec.scenario.iterationInTest;
	const userUuid = `${data.runId}-0000-4000-8000-${index.toString(16).padStart(12, '0')}`;
	const response = http.post(`${BASE_URL}/api/v1/bookings`, JSON.stringify(bookingRequest(index)), {
		headers: {
			'Content-Type': 'application/json',
			'X-Internal-Token': INTERNAL_TOKEN,
			'X-User-Id': userUuid,
			'X-Account-Type': 'USER',
			'Idempotency-Key': `${data.runId}-${index}`,
		},
		timeout: REQUEST_TIMEOUT,
	});
	countResponse(response);
	check(response, { '201 또는 409': (r) => r.status === 201 || r.status === 409 });
}

// 성인 1명(대표 참가자)과 적용 중인 필수 약관 동의를 담은 요청 본문을 만든다.
function bookingRequest(index) {
	return {
		programUuid: PROGRAM_UUID,
		scheduleUuid: SCHEDULE_UUID,
		adultCount: 1,
		youthCount: 0,
		contactName: '부하테스트',
		contactPhone: '01012345678',
		contactEmail: `load${index}@example.com`,
		participants: [
			{ representative: true, name: '부하테스트', age: 30, gender: 'MALE', type: 'ADULT' },
		],
		agreedTermsUuids: [TERMS_UUID],
	};
}

// 응답을 결과 종류별 카운터에 나눠 센다. status 0은 연결 실패·타임아웃이다.
function countResponse(response) {
	if (response.status === 0) {
		transportError.add(1, { error_code: String(response.error_code) });
	} else if (response.status === 201) {
		created.add(1);
	} else if (response.status === 409 && errorCodeOf(response) === 'SCHEDULE_SEATS_INSUFFICIENT') {
		seatsInsufficient.add(1);
	} else if (response.status >= 500) {
		serverError.add(1);
	} else {
		otherClientError.add(1);
		console.warn(`예상 밖 응답 ${response.status}: ${response.body}`);
	}
}

function errorCodeOf(response) {
	try {
		return response.json('error.code');
	} catch (e) {
		return null;
	}
}
