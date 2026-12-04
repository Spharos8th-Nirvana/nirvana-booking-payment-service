# 저장소 작업 지침

- 작업 전에 [README.md](README.md)와 [CONTRIBUTING.md](CONTRIBUTING.md)를 확인합니다.
- 팀 컨벤션에서 작업에 해당하는 항목을 확인하고 기존 구조와 API 계약을 따릅니다.
- 기능 구현이나 버그 수정 요청을 받으면 해당 레포에서 관련 이슈를 검색합니다. 관련 이슈가 없으면 [조직 공용 이슈 템플릿](https://github.com/Spharos8th-Nirvana/.github/tree/main/.github/ISSUE_TEMPLATE)으로 이슈를 자동 생성합니다. 단순 문서 수정은 이슈 없이 PR로 진행할 수 있습니다.
- 변경 계획을 먼저 보여주고 사용자 확인 후 수정합니다.
- 변경 후 관련 빌드와 테스트를 실행하고, 실행 여부와 결과를 기록합니다.
- 변경 결과를 보여주고 GitHub에 올리기 전에 사용자 확인을 받습니다.

## 아키텍처

이 Spring 애플리케이션의 `payment` 모듈에 헥사고날 아키텍처를 적용한다. `booking`의 내부 구조는 예약 담당자가 정한다.

- `payment.domain`은 결제·환불 거래 상태와 업무 규칙을 담는다. `application.service`는 입력 포트(`application.port.in`)의 유스케이스를 구현한다.
- 출력 포트(`application.port.out`)는 PG 연동, 거래 저장, 결제 결과 전달에 둔다. `adapter.out`은 출력 포트를 구현하고 HTTP 및 PG 웹훅은 `adapter.in`에서 유스케이스를 호출한다.
- Payment는 검증된 결제 결과를 합의된 모듈 간 계약으로 Booking에 전달한다. 예약 확정과 재고 반영은 Booking이 담당한다.
- 첫 구현은 PG 승인 → 결제 거래 상태 저장 → Booking에 결과 전달 순서로 진행한다. 정상 승인과 중복 승인 통지를 Payment에서 검증한다.
