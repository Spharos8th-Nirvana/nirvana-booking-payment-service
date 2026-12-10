// 로그인 → 홈 목록 → 상세 → 예약 화면 → 예약 → 결제 대상 대기 → 결제 준비 (→ 승인 → 확정 대기) 전체 흐름 부하 테스트.
// 모든 요청은 게이트웨이로 보낸다. 호출 경로·쿼리·페이지 크기는 nirvana-frontend(develop)가 실제로 부르는 것을 따른다. (#166)
// APPROVE=true면 결제창 대신 k6가 만든 paymentKey로 승인 API를 부른다. 이때 앱은 가짜 토스를 바라봐야 한다(perf/full-stack/README.md).
import http from 'k6/http';
import exec from 'k6/execution';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8000';
const PASSWORD = __ENV.TEST_USER_PASSWORD;
const USERS = Number(__ENV.USERS || 20000);
const USER_OFFSET = Number(__ENV.USER_OFFSET || 0);
// stairs: 한 번에 계단(STAGES), constant: VUS를 RAMP 동안 올려 DURATION 유지, shared: VUS가 TOTAL_USERS명을 한 번씩 나눠 돈다
const MODE = __ENV.MODE || 'stairs';
const STAGES = __ENV.STAGES || '10:1m,50:1m,100:1m,200:1m';
const RAMP = __ENV.RAMP || '20s';
const VUS = Number(__ENV.VUS || 10);
const DURATION = __ENV.DURATION || '1m';
const TOTAL_USERS = Number(__ENV.TOTAL_USERS || USERS);
const MAX_DURATION = __ENV.MAX_DURATION || '2h';
const THINK_MIN_S = Number(__ENV.THINK_MIN_S || 1);
const THINK_MAX_S = Number(__ENV.THINK_MAX_S || 3);
const REQUEST_TIMEOUT = __ENV.REQUEST_TIMEOUT || '30s';
const TARGET_WAIT_TIMEOUT_MS = Number(__ENV.TARGET_WAIT_TIMEOUT_MS || 30000);
const TARGET_POLL_INTERVAL_MS = Number(__ENV.TARGET_POLL_INTERVAL_MS || 200);
// 액세스 토큰 수명이 15분이라 그보다 먼저 다시 로그인한다
const TOKEN_REUSE_MS = Number(__ENV.TOKEN_REUSE_MS || 10 * 60 * 1000);
const MAX_ERROR_RATE = Number(__ENV.MAX_ERROR_RATE || 0.05);
// 결제 준비는 알려진 deadlock(1213) 500이 있어 기준을 따로 둔다 (#165 확인 실행 약 0.8%)
const PREPARE_MAX_ERROR_RATE = Number(__ENV.PREPARE_MAX_ERROR_RATE || 0.2);
const APPROVE = (__ENV.APPROVE || 'false') === 'true';
const CONFIRM_WAIT_TIMEOUT_MS = Number(__ENV.CONFIRM_WAIT_TIMEOUT_MS || 30000);
const CONFIRM_POLL_INTERVAL_MS = Number(__ENV.CONFIRM_POLL_INTERVAL_MS || 300);
const APPROVE_MAX_ERROR_RATE = Number(__ENV.APPROVE_MAX_ERROR_RATE || MAX_ERROR_RATE);
const ABORT_ON_FAIL = (__ENV.ABORT_ON_FAIL || 'true') === 'true';
const STAGE_TAG = __ENV.STAGE_TAG || '';

if (!PASSWORD) {
	throw new Error('TEST_USER_PASSWORD 환경변수가 필요합니다 (local-stack/env/secrets.env).');
}

const STEPS = ['login', 'home', 'detail', 'booking_page', 'booking', 'target_wait', 'prepare']
	.concat(APPROVE ? ['approve', 'confirm_wait'] : []);
const stepDuration = {};
for (const step of STEPS) {
	stepDuration[step] = new Trend(`step_${step}`, true);
}
const approveDuration = new Trend('payment_approve_duration', true);
const confirmWait = new Trend('booking_confirm_wait', true);
const approve5xx = new Counter('approve_5xx');
const confirmWaitTimeout = new Counter('booking_confirm_wait_timeout');
const flowDuration = new Trend('flow_duration', true);
const stepFailed = new Rate('step_failed');
const flowCompleted = new Counter('flow_completed');
const prepare5xx = new Counter('prepare_5xx');
const targetNotReady = new Counter('payment_target_not_ready');
const targetWaitTimeout = new Counter('payment_target_wait_timeout');
const loginRateLimited = new Counter('login_rate_limited');

export const options = {
	scenarios: { flow: scenario() },
	summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max', 'count'],
	thresholds: thresholds(),
	tags: STAGE_TAG ? { stage: STAGE_TAG } : {},
};

// 결제 대상 준비 중(409)은 예상한 응답이라 http_req_failed에서 뺀다.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 299 }, 409));

function scenario() {
	if (MODE === 'constant') {
		return {
			executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '30s',
			stages: [{ target: VUS, duration: RAMP }, { target: VUS, duration: DURATION }, { target: 0, duration: '10s' }],
		};
	}
	if (MODE === 'shared') {
		return { executor: 'shared-iterations', vus: VUS, iterations: TOTAL_USERS, maxDuration: MAX_DURATION };
	}
	return { executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '30s', stages: stairStages() };
}

// 단계별 실패율이 기준을 넘으면 멈춘다. 30초는 데워지는 동안의 실패로 멈추지 않게 기다린다.
function thresholds() {
	const result = { http_req_duration: ['p(95)>=0'] };
	for (const step of STEPS) {
		const limit = { prepare: PREPARE_MAX_ERROR_RATE, approve: APPROVE_MAX_ERROR_RATE }[step] || MAX_ERROR_RATE;
		result[`step_failed{step:${step}}`] = [{ threshold: `rate<${limit}`, abortOnFail: ABORT_ON_FAIL, delayAbortEval: '30s' }];
	}
	return result;
}

// VU마다 한 번 로그인한 토큰을 다시 쓴다. shared 모드는 반복마다 다른 사용자다.
let session = null;

export function setup() {
	const response = http.get(`${BASE_URL}/api/v1/programs?size=100`, { tags: { name: 'setup' } });
	if (response.status !== 200 || response.json('data.content').length === 0) {
		throw new Error(`프로그램 목록을 읽지 못했습니다 ${response.status}: ${response.body}`);
	}
	return { runId: (__ENV.RUN_ID || Date.now().toString(36)).slice(-10) };
}

export default function (data) {
	tagCurrentStage();
	const startedAt = Date.now();
	const userIndex = MODE === 'shared'
		? (exec.scenario.iterationInTest + USER_OFFSET) % USERS + 1
		: (exec.vu.idInTest - 1 + USER_OFFSET) % USERS + 1;
	if (MODE === 'shared' || !session || session.userIndex !== userIndex || Date.now() - session.loginAt > TOKEN_REUSE_MS) {
		session = login(userIndex);
		if (!session) {
			sleep(1);
			return;
		}
		think();
	}

	const programs = home();
	if (!programs) {
		return;
	}
	think();
	const program = programs[Math.floor(Math.random() * programs.length)];
	const detail = programDetail(program.programUuid, program.templeUuid, 'detail');
	if (!detail) {
		return;
	}
	think();
	const terms = bookingPage(program.programUuid, program.templeUuid);
	if (!terms) {
		return;
	}
	think();
	const schedule = detail.schedules[Math.floor(Math.random() * detail.schedules.length)];
	const bookingUuid = placeBooking(data, userIndex, program, schedule, terms, detail.category);
	if (!bookingUuid) {
		return;
	}
	const payment = prepareWhenTargetReady(data, bookingUuid);
	if (!payment) {
		return;
	}
	if (APPROVE) {
		think();
		if (!approve(payment) || !waitConfirmed(bookingUuid)) {
			return;
		}
	}
	flowCompleted.add(1);
	flowDuration.add(Date.now() - startedAt);
	think();
}

// 1단계: 로그인. 사용자마다 다른 X-Forwarded-For를 붙여 게이트웨이의 IP당 로그인 제한(1분 20회)에 걸리지 않게 한다.
function login(userIndex) {
	const email = `loadtest-${String(userIndex).padStart(5, '0')}@loadtest.local`;
	const response = http.post(`${BASE_URL}/api/v1/auth/login`, JSON.stringify({ email, password: PASSWORD }), {
		headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': fakeIp(userIndex) },
		tags: { step: 'login', name: 'POST /api/v1/auth/login' },
		timeout: REQUEST_TIMEOUT,
	});
	stepDuration.login.add(response.timings.duration);
	if (response.status === 429) {
		loginRateLimited.add(1);
	}
	const ok = check(response, { '로그인 200': (r) => r.status === 200 && !!r.json('data.accessToken') });
	stepFailed.add(!ok, { step: 'login' });
	if (!ok) {
		warnUnexpected('로그인', response);
		return null;
	}
	return { userIndex, token: response.json('data.accessToken'), loginAt: Date.now() };
}

// 2단계: 홈. 프론트 홈은 프로그램 목록(size=100)과 사찰 목록(이름순, size=100)을 동시에 부른다.
function home() {
	const started = Date.now();
	const [programs, temples] = http.batch([
		get('/api/v1/programs?size=100', 'home', 'GET /api/v1/programs'),
		get('/api/v1/temples?sort=NAME_ASC&size=100', 'home', 'GET /api/v1/temples'),
	]);
	stepDuration.home.add(Date.now() - started);
	const ok = check(programs, { '프로그램 목록 200': (r) => r.status === 200 && r.json('data.content').length > 0 })
		& check(temples, { '사찰 목록 200': (r) => r.status === 200 });
	stepFailed.add(!ok, { step: 'home' });
	if (!ok) {
		warnUnexpected('홈', programs.status === 200 ? temples : programs);
		return null;
	}
	return programs.json('data.content');
}

// 3단계: 상세. 프론트 getProgramDetail: 프로그램 상세 → (사찰 상세, 회차 목록 size=100, 남은 자리 89일) 동시 → 같은 사찰 프로그램 목록.
// 예약 화면(step=booking_page)도 같은 getProgramDetail을 부르므로 이 함수를 같이 쓴다.
function programDetail(programUuid, templeUuid, step) {
	const started = Date.now();
	const program = http.get(`${BASE_URL}/api/v1/programs/${programUuid}`, params(step, 'GET /api/v1/programs/{programUuid}'));
	if (program.status !== 200) {
		return failStep(step, started, '프로그램 상세', program);
	}
	const today = koreanDate(0);
	const [temple, schedules, availability] = http.batch([
		get(`/api/v1/temples/${templeUuid}`, step, 'GET /api/v1/temples/{templeUuid}'),
		get(`/api/v1/programs/${programUuid}/schedules?size=100`, step, 'GET /api/v1/programs/{programUuid}/schedules'),
		get(`/api/v1/bookings/availability?programUuid=${programUuid}&from=${today}&to=${koreanDate(89)}`, step,
			'GET /api/v1/bookings/availability'),
	]);
	let templePrograms = null;
	if (step === 'detail') {
		templePrograms = http.get(`${BASE_URL}/api/v1/programs?size=100&templeUuid=${templeUuid}`,
			params(step, 'GET /api/v1/programs?templeUuid'));
	}
	const scheduleList = schedules.status === 200 ? schedules.json('data.content') : [];
	const ok = temple.status === 200 && schedules.status === 200 && availability.status === 200 && scheduleList.length > 0
		&& (templePrograms === null || templePrograms.status === 200);
	check(null, { [`${step} 200`]: () => ok });
	if (!ok) {
		const bad = [temple, schedules, availability, templePrograms].find((r) => r && r.status !== 200) || schedules;
		return failStep(step, started, step, bad);
	}
	if (step === 'detail') {
		stepDuration.detail.add(Date.now() - started);
		stepFailed.add(false, { step });
	}
	return { schedules: scheduleList, category: program.json('data.category') };
}

// 4단계: 예약 화면. getProgramDetail을 다시 부르고 적용 중인 약관을 읽는다.
function bookingPage(programUuid, templeUuid) {
	const started = Date.now();
	if (!programDetail(programUuid, templeUuid, 'booking_page')) {
		return null;
	}
	const terms = http.get(`${BASE_URL}/api/v1/booking-terms?programUuid=${programUuid}`,
		params('booking_page', 'GET /api/v1/booking-terms'));
	if (terms.status !== 200) {
		return failStep('booking_page', started, '약관', terms);
	}
	stepDuration.booking_page.add(Date.now() - started);
	stepFailed.add(false, { step: 'booking_page' });
	return terms.json('data').filter((t) => t.required).map((t) => t.bookingTermsUuid);
}

// 5단계: 예약 신청 (프론트에 아직 연결 전이라 예약 API 계약을 따른다). 성인 1명.
function placeBooking(data, userIndex, program, schedule, terms, category) {
	const body = {
		programUuid: program.programUuid,
		scheduleUuid: schedule.scheduleUuid,
		adultCount: 1,
		youthCount: 0,
		contactName: '부하테스트',
		contactPhone: '01012345678',
		contactEmail: `loadtest-${userIndex}@loadtest.local`,
		participants: [{ representative: true, name: '부하테스트', age: 30, gender: 'MALE', type: 'ADULT' }],
		agreedTermsUuids: terms,
	};
	const key = `${data.runId}-b-${exec.vu.idInTest}-${exec.vu.iterationInScenario}`;
	const response = http.post(`${BASE_URL}/api/v1/bookings`, JSON.stringify(body), {
		headers: authHeaders({ 'Content-Type': 'application/json', 'Idempotency-Key': key }),
		tags: { step: 'booking', name: 'POST /api/v1/bookings', category },
		timeout: REQUEST_TIMEOUT,
	});
	stepDuration.booking.add(response.timings.duration);
	const ok = check(response, { '예약 201': (r) => r.status === 201 });
	stepFailed.add(!ok, { step: 'booking' });
	if (!ok) {
		warnUnexpected('예약', response);
		return null;
	}
	return response.json('data.bookingUuid');
}

// 6·7단계: 결제 대상(Kafka로 만들어짐)이 생길 때까지 결제 준비를 다시 보내고, 생기면 그 응답을 결제 준비 결과로 센다.
function prepareWhenTargetReady(data, bookingUuid) {
	const bookedAt = Date.now();
	const requestParams = {
		headers: authHeaders({ 'Content-Type': 'application/json', 'Idempotency-Key': `${data.runId}-p-${bookingUuid}` }),
		tags: { step: 'prepare', name: 'POST /api/v1/bookings/{bookingUuid}/payments' },
		timeout: REQUEST_TIMEOUT,
	};
	const body = JSON.stringify({ method: 'CARD' });
	for (;;) {
		const sentAt = Date.now();
		const response = http.post(`${BASE_URL}/api/v1/bookings/${bookingUuid}/payments`, body, requestParams);
		if (!(response.status === 409 && errorCodeOf(response) === 'PAYMENT_TARGET_NOT_READY')) {
			stepDuration.target_wait.add(sentAt - bookedAt);
			stepFailed.add(false, { step: 'target_wait' });
			return recordPrepare(response);
		}
		targetNotReady.add(1);
		if (Date.now() - bookedAt >= TARGET_WAIT_TIMEOUT_MS) {
			targetWaitTimeout.add(1);
			stepFailed.add(true, { step: 'target_wait' });
			return false;
		}
		sleep(TARGET_POLL_INTERVAL_MS / 1000);
	}
}

function recordPrepare(response) {
	stepDuration.prepare.add(response.timings.duration);
	if (response.status >= 500) {
		prepare5xx.add(1);
	}
	const ok = check(response, { '결제 준비 201 READY': (r) => r.status === 201 && r.json('data.status') === 'READY' });
	stepFailed.add(!ok, { step: 'prepare' });
	if (!ok) {
		warnUnexpected('결제 준비', response);
		return null;
	}
	return response.json('data');
}

// 8단계: 카드 승인. 결제창이 돌려줄 paymentKey를 k6가 만들어 프론트 confirmPayment와 같은 본문으로 보낸다.
function approve(payment) {
	const body = { paymentKey: `fake_${payment.paymentUuid.replace(/-/g, '')}`, orderId: payment.orderId, amount: payment.amount };
	const response = http.post(`${BASE_URL}/api/v1/payments/${payment.paymentUuid}/confirm`, JSON.stringify(body), {
		headers: authHeaders({ 'Content-Type': 'application/json' }),
		tags: { step: 'approve', name: 'POST /api/v1/payments/{paymentUuid}/confirm' },
		timeout: REQUEST_TIMEOUT,
	});
	stepDuration.approve.add(response.timings.duration);
	approveDuration.add(response.timings.duration);
	if (response.status >= 500) {
		approve5xx.add(1);
	}
	const ok = check(response, { '승인 200 SUCCEEDED': (r) => r.status === 200 && r.json('data.status') === 'SUCCEEDED' });
	stepFailed.add(!ok, { step: 'approve' });
	if (!ok) {
		warnUnexpected('승인', response);
	}
	return ok;
}

// 9단계: 결제 성공 이벤트로 예약이 CONFIRMED가 될 때까지 예약 결과를 다시 읽는다 (프론트 결제 성공 화면이 확정을 확인하는 방식).
function waitConfirmed(bookingUuid) {
	const started = Date.now();
	for (;;) {
		const response = http.get(`${BASE_URL}/api/v1/bookings/${bookingUuid}`, params('confirm_wait', 'GET /api/v1/bookings/{bookingUuid}'));
		if (response.status === 200 && response.json('data.status') === 'CONFIRMED') {
			stepDuration.confirm_wait.add(Date.now() - started);
			confirmWait.add(Date.now() - started);
			stepFailed.add(false, { step: 'confirm_wait' });
			return true;
		}
		if (Date.now() - started >= CONFIRM_WAIT_TIMEOUT_MS) {
			confirmWaitTimeout.add(1);
			stepFailed.add(true, { step: 'confirm_wait' });
			warnUnexpected('확정 대기 시간 초과', response);
			return false;
		}
		sleep(CONFIRM_POLL_INTERVAL_MS / 1000);
	}
}

function failStep(step, started, label, response) {
	stepDuration[step].add(Date.now() - started);
	stepFailed.add(true, { step });
	warnUnexpected(label, response);
	return null;
}

// 로그인한 사용자는 공개 조회에도 토큰을 붙인다(프론트 serverApiRequest가 쿠키의 토큰을 붙임). 게이트웨이가 토큰 검증·차단 확인을 한다.
function authHeaders(extra) {
	return Object.assign({ Authorization: `Bearer ${session.token}` }, extra || {});
}

function params(step, name) {
	return { headers: authHeaders(), tags: { step, name }, timeout: REQUEST_TIMEOUT };
}

function get(path, step, name) {
	return ['GET', `${BASE_URL}${path}`, null, params(step, name)];
}

function think() {
	sleep(THINK_MIN_S + Math.random() * (THINK_MAX_S - THINK_MIN_S));
}

function fakeIp(index) {
	return `10.${(index >> 16) & 255}.${(index >> 8) & 255}.${index & 255}`;
}

// 한국 날짜 "YYYY-MM-DD" (오늘 + days일)
function koreanDate(days) {
	const kst = new Date(Date.now() + 9 * 3600 * 1000 + days * 86400 * 1000);
	return kst.toISOString().slice(0, 10);
}

// stairs 모드에서 지금 유지 중인 단계의 VU 수를 stage 태그로 붙여 JSON 출력에서 단계별로 나눠 볼 수 있게 한다.
function tagCurrentStage() {
	if (MODE !== 'stairs') {
		return;
	}
	const elapsedMs = exec.instance.currentTestRunDuration;
	let endMs = 0;
	for (const hold of parseStages(STAGES)) {
		endMs += durationMs(RAMP) + hold.ms;
		if (elapsedMs < endMs) {
			exec.vu.metrics.tags.stage = String(hold.vus);
			return;
		}
	}
	exec.vu.metrics.tags.stage = 'rampdown';
}

function stairStages() {
	const stages = [];
	for (const hold of parseStages(STAGES)) {
		stages.push({ target: hold.vus, duration: RAMP });
		stages.push({ target: hold.vus, duration: hold.hold });
	}
	stages.push({ target: 0, duration: RAMP });
	return stages;
}

function parseStages(value) {
	return value.split(',').map((item) => {
		const [vus, hold] = item.trim().split(':');
		if (!/^\d+$/.test(vus) || !hold) {
			throw new Error(`STAGES 형식은 "VU:유지시간,..."입니다. 받은 값: ${value}`);
		}
		return { vus: Number(vus), hold, ms: durationMs(hold) };
	});
}

function durationMs(value) {
	const match = /^(\d+)(ms|s|m|h)$/.exec(value);
	if (!match) {
		throw new Error(`시간 형식은 300ms, 30s, 2m, 1h 중 하나입니다. 받은 값: ${value}`);
	}
	return Number(match[1]) * { ms: 1, s: 1000, m: 60000, h: 3600000 }[match[2]];
}

function warnUnexpected(step, response) {
	if (!response) {
		return;
	}
	console.warn(`${step} 예상 밖 응답 ${response.status}: ${String(response.body).slice(0, 300)}`);
}

function errorCodeOf(response) {
	try {
		return response.json('error.code');
	} catch (e) {
		return null;
	}
}
