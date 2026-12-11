// 조회 전용 부하 테스트: 로그인 없이 홈 목록 → 검색·필터 → 상세 → 회차·남은 자리 → 사찰 상세를 쉬지 않고 반복한다. (#166)
// 반복 1번 = 요청 1개라서 도착률(RATE)이 곧 초당 요청 수다. 요청 종류는 JOURNEY 순서대로 돌아가며 고른다.
// 경로·쿼리·페이지 크기는 nirvana-frontend(develop)와 프로그램 서비스 컨트롤러를 따른다. 검색은 서버 검색 파라미터를 쓴다.
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8000';
// 이번 실행의 목표 초당 요청 수. START_RATE에서 RAMP 동안 올린 뒤 DURATION 유지한다
const RATE = Number(__ENV.RATE || 10);
const START_RATE = Number(__ENV.START_RATE || Math.max(1, Math.floor(RATE / 2)));
const RAMP = __ENV.RAMP || '20s';
const DURATION = __ENV.DURATION || '1m';
// 응답이 느려지면 VU가 더 필요하다. 모자라면 dropped_iterations로 남는다
const PRE_VUS = Number(__ENV.PRE_VUS || Math.max(10, Math.ceil(RATE / 5)));
const MAX_VUS = Number(__ENV.MAX_VUS || Math.min(3000, Math.max(50, RATE * 2)));
const PAGE_SIZE = Number(__ENV.PAGE_SIZE || 100);
// 상세에 쓸 프로그램을 setup에서 목록 몇 페이지만큼 모은다. setup 값은 VU마다 복사되므로 크게 잡지 않는다
const POOL_PAGES = Number(__ENV.POOL_PAGES || 5);
const REQUEST_TIMEOUT = __ENV.REQUEST_TIMEOUT || '15s';
const MAX_ERROR_RATE = Number(__ENV.MAX_ERROR_RATE || 0.05);
const ABORT_ON_FAIL = (__ENV.ABORT_ON_FAIL || 'true') === 'true';
const STAGE_TAG = __ENV.STAGE_TAG || '';

// 화면 흐름 순서. 홈(프로그램·사찰 목록) → 검색 → 사찰 검색 → 상세(프로그램·사찰·회차·남은 자리) → 사찰의 프로그램 목록
const JOURNEY = ['home_programs', 'home_temples', 'search', 'temple_search', 'detail', 'temple_detail', 'schedules',
	'availability', 'temple_programs'];
const CATEGORIES = ['TEMPLE_STAY', 'TEMPLE_FOOD', 'MINDFULNESS', 'SEON_MUDO', 'OTHER'];
// 시드 이름에 있는 말(사찰명 뿌리·체험 이름)과 없는 말을 섞는다
const KEYWORDS = ['템플스테이', '명상', '사찰음식', '선무도', '체험', '봉은', '해인', '송광', '지리산', '정혜', '108배',
	'발우공양', '주말', '가족', '외국인', '부하시험사', '없는검색어'];
const REGIONS = ['11', '26', '27', '28', '29', '30', '31', '36', '41', '43', '44', '46', '47', '48', '50', '51', '52'];

const stepDuration = {};
for (const step of JOURNEY) {
	stepDuration[step] = new Trend(`step_${step}`, true);
}
const stepFailed = new Rate('step_failed');

export const options = {
	scenarios: {
		browse: {
			executor: 'ramping-arrival-rate', startRate: START_RATE, timeUnit: '1s',
			preAllocatedVUs: PRE_VUS, maxVUs: MAX_VUS,
			stages: [{ target: RATE, duration: RAMP }, { target: RATE, duration: DURATION }],
		},
	},
	summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max', 'count'],
	thresholds: thresholds(),
	tags: STAGE_TAG ? { stage: STAGE_TAG } : {},
	// 요청 URL마다 시계열이 생기지 않게 name 태그로 묶는다
	systemTags: ['status', 'method', 'name', 'scenario', 'expected_response'],
};

// 단계별 실패율이 기준을 넘으면 멈춘다. 30초는 데워지는 동안의 실패로 멈추지 않게 기다린다.
function thresholds() {
	const result = { http_req_duration: ['p(95)>=0'] };
	for (const step of JOURNEY) {
		result[`step_failed{step:${step}}`] = [{ threshold: `rate<${MAX_ERROR_RATE}`, abortOnFail: ABORT_ON_FAIL, delayAbortEval: '30s' }];
	}
	return result;
}

// 상세·회차·사찰 상세에 쓸 판매 중 프로그램(프로그램 UUID, 사찰 UUID)을 목록 API로 모은다
export function setup() {
	const programs = [];
	for (let page = 0; page < POOL_PAGES; page++) {
		const response = http.get(`${BASE_URL}/api/v1/programs?size=100&page=${page}`, { tags: { name: 'setup' } });
		if (response.status !== 200) {
			throw new Error(`프로그램 목록을 읽지 못했습니다 ${response.status}: ${response.body}`);
		}
		const content = response.json('data.content');
		content.forEach((p) => programs.push({ programUuid: p.programUuid, templeUuid: p.templeUuid }));
		if (content.length < 100) {
			break;
		}
	}
	if (programs.length === 0) {
		throw new Error('판매 중 프로그램이 없습니다. 시드를 확인하세요.');
	}
	console.log(`상세용 프로그램 ${programs.length}개`);
	return { programs };
}

export default function (data) {
	const step = JOURNEY[exec.scenario.iterationInTest % JOURNEY.length];
	const program = data.programs[Math.floor(Math.random() * data.programs.length)];
	const response = http.get(`${BASE_URL}${pathOf(step, program)}`, {
		tags: { step, name: nameOf(step) },
		timeout: REQUEST_TIMEOUT,
	});
	stepDuration[step].add(response.timings.duration);
	const ok = check(response, { [`${step} 200`]: (r) => r.status === 200 });
	stepFailed.add(!ok, { step });
	if (!ok && Math.random() < 0.01) {
		console.warn(`${step} 예상 밖 응답 ${response.status}: ${String(response.body).slice(0, 200)}`);
	}
}

function pathOf(step, program) {
	switch (step) {
	case 'home_programs':
		return `/api/v1/programs?size=${PAGE_SIZE}`;
	case 'home_temples':
		return `/api/v1/temples?sort=NAME_ASC&size=${PAGE_SIZE}`;
	case 'search':
		return `/api/v1/programs?${searchQuery()}`;
	case 'temple_search':
		return `/api/v1/temples?sort=NAME_ASC&size=${PAGE_SIZE}&region=${pickOne(REGIONS)}`
			+ (Math.random() < 0.4 ? `&keyword=${encodeURIComponent(pickOne(KEYWORDS))}` : '');
	case 'detail':
		return `/api/v1/programs/${program.programUuid}`;
	case 'temple_detail':
		return `/api/v1/temples/${program.templeUuid}`;
	case 'schedules':
		return `/api/v1/programs/${program.programUuid}/schedules?size=100`;
	case 'availability':
		return `/api/v1/bookings/availability?programUuid=${program.programUuid}&from=${koreanDate(0)}&to=${koreanDate(89)}`;
	default:
		return `/api/v1/programs?size=${PAGE_SIZE}&templeUuid=${program.templeUuid}`;
	}
}

// 검색어·지역·유형·날짜·외국어·가격 중 1~3개를 무작위로 고른다 (ProgramSearchRequest)
function searchQuery() {
	const makers = [
		() => `keyword=${encodeURIComponent(pickOne(KEYWORDS))}`,
		() => `region=${pickOne(REGIONS)}`,
		() => `category=${pickOne(CATEGORIES)}`,
		() => `date=${koreanDate(Math.floor(Math.random() * 90))}`,
		() => 'languageSupport=true',
		() => `minPrice=${10000 * Math.floor(Math.random() * 5)}&maxPrice=${50000 + 10000 * Math.floor(Math.random() * 10)}`,
	];
	const count = 1 + Math.floor(Math.random() * 3);
	const chosen = makers.sort(() => Math.random() - 0.5).slice(0, count).map((make) => make());
	return [`size=${PAGE_SIZE}`].concat(chosen).join('&');
}

function nameOf(step) {
	return {
		home_programs: 'GET /api/v1/programs', home_temples: 'GET /api/v1/temples', search: 'GET /api/v1/programs?검색',
		temple_search: 'GET /api/v1/temples?검색', detail: 'GET /api/v1/programs/{programUuid}',
		temple_detail: 'GET /api/v1/temples/{templeUuid}', schedules: 'GET /api/v1/programs/{programUuid}/schedules',
		availability: 'GET /api/v1/bookings/availability', temple_programs: 'GET /api/v1/programs?templeUuid',
	}[step];
}

function pickOne(list) {
	return list[Math.floor(Math.random() * list.length)];
}

// 한국 날짜 "YYYY-MM-DD" (오늘 + days일)
function koreanDate(days) {
	const kst = new Date(Date.now() + 9 * 3600 * 1000 + days * 86400 * 1000);
	return kst.toISOString().slice(0, 10);
}
