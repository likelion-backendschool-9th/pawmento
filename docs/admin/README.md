# admin

운영자 화면·API의 담당 경계와 기능별 계획을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#45](https://github.com/likelion-backendschool-9th/pawmento/issues/45) | 설계 골격(이 README) | 이 문서 |
| [#92](https://github.com/likelion-backendschool-9th/pawmento/issues/92) | 신고 목록·상세·처리 계약 | [신고 관리 계획](report-management.md) |
| [#645](https://github.com/likelion-backendschool-9th/pawmento/issues/645) | 관리자 페이지 운영 조회와 가입·활성 현황 | [관리자 대시보드](dashboard.md) |

## 구현 작업과 의존 관계

[PR #646](https://github.com/likelion-backendschool-9th/pawmento/pull/646)의 포함 범위다. 아래 경로는 관리자 웹 화면 기준이다. 새 기능 문서는 구현 이슈를 시작할 때 만들고 화면·API·수집·데모 표본을 같이 적는다. 실제 조회 화면은 해당 API가 배포되고 프론트가 연결된 때 연다.

| 페이지 | 기능 문서 | 이슈 | 구현 순서와 선행 계약 |
| --- | --- | --- | --- |
| 운영 현황 `/admin` | [dashboard.md](dashboard.md) | [#744 공통 진입·데모](https://github.com/likelion-backendschool-9th/pawmento/issues/744) · [#747 신고 상태 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/747) · [#751 가입·첫 기록 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/751) · [#752 현황 연결](https://github.com/likelion-backendschool-9th/pawmento/issues/752) | 요약 카드는 각 집계 준비 후 연결한다. 최근 신고는 #666, 오류 요약은 #754를 사용한다. |
| 신고 관리 `/admin/reports` | [report-management.md](report-management.md#관리자-신고-화면-연동) | [#92 신고 계약](https://github.com/likelion-backendschool-9th/pawmento/issues/92) · [#666 목록](https://github.com/likelion-backendschool-9th/pawmento/issues/666) · [#745 상세](https://github.com/likelion-backendschool-9th/pawmento/issues/745) · [#746 처리·기각](https://github.com/likelion-backendschool-9th/pawmento/issues/746) | 상세와 처리는 #92의 해당 API가 연결되는 배포부터 연다. |
| 회원 조회 `/admin/members` | `members.md` · [합의 기준](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md#2-회원-조회-645-r2) | [#665 기본 API](https://github.com/likelion-backendschool-9th/pawmento/issues/665) · [#748 소유 수·관련 신고](https://github.com/likelion-backendschool-9th/pawmento/issues/748) · [#749 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/749) | 기본 조회부터 연결하고 추가 API에 따라 소유 수와 신고·조치 이력을 연다. |
| 질문 관리 `/admin/questions` | `questions.md` · [#31 계약](../question/question-flow.md#권한과-도메인-경계-31-r1) | [#750 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/750) | 기존 #31 API로 목록·상세·검색·필터와 등록·수정·활성 전환을 연결한다. |
| 유입·활성 `/admin/traffic` · `/admin/feature-usage` · `/admin/retention` | `activity.md` · [합의 기준](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md#5-트래픽기능-사용리텐션-645-r6) | [#756 브라우저 행동](https://github.com/likelion-backendschool-9th/pawmento/issues/756) · [#757 수신·수집](https://github.com/likelion-backendschool-9th/pawmento/issues/757) · [#758 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/758) · [#759 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/759) | 수신 계약 후 브라우저 이벤트를 연결하고 수집·집계가 준비되면 방문·단계 이탈·리텐션·활성 시간을 연다. |
| 서비스 오류 `/admin/errors` | `errors.md` · [합의 기준](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md#4-서비스-오류-현황-645-r4) | [#753 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/753) · [#754 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/754) · [#755 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/755) | 등록과 사진 단계별 결과를 수집한 뒤 오류율·수집 상태·추적 ID를 연결한다. |
| AI·엽서 `/admin/ai-postcards` | `ai-postcards.md` · [합의 기준](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md#6-ai-사용량과-엽서-기록-분석-645-r7) | [#756 엽서 브라우저 행동](https://github.com/likelion-backendschool-9th/pawmento/issues/756) · [#760 작업·호출·이용 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/760) · [#761 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/761) · [#762 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/762) | 수집과 집계가 준비되면 요청·호출·사용량·비용과 생성·열람·재생성을 연결한다. |

각 구현 이슈에는 PR 한 개를 연결한다. 세부 기능을 시작할 때 [#646 운영 합의 원문](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md)과 [기능별 데모 표본 초안](https://github.com/likelion-backendschool-9th/pawmento/blob/1cb3c1a093481cc30aa5a2fa864dd881cb8c22b8/docs/admin/operations-demo-data.md)을 참고해 기능 문서에 옮긴다. 이벤트의 수집 시점·저장·운영 로그 접근은 [#646 담당 합의](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md#담당과-합의할-사항)를 따른다. 가입 후 24시간 내 등록률, UTM·GA4, 전체 서비스 오류 검색·알림은 [#646의 후속 범위](https://github.com/likelion-backendschool-9th/pawmento/blob/f65952fca852af86adc22a2cf144113f1e8690d1/docs/admin/operations.md#후속-범위)에서 추적한다.

## 담당과 경계

회의(2026-11-16) 기준 도균 담당 후보:

- 커뮤니티 **신고 관리**
- 우체통 **엽서 판매 관리**

겹치지 않게 둘 것:

- **관리자 계정·역할(권한)** 자체는 계정(member) 담당(다윗)
- 관리자 API 경로는 `/api/v1/admin/**`로 통일하고 관리 대상 도메인이 유스케이스와 컨트롤러를 소유한다. 질문은 `/api/v1/admin/questions`를 사용한다. (고침 #31: PR #163에서 결정한 경로 규칙을 담당·경계로 이동)
- **질문 풀 관리** API·화면은 [질문 도메인의 API 계약](../question/README.md#api-제안)(#30 / #31, 선아)을 따른다. 질문 관리자 경로는 `/admin/questions`이며 question 도메인의 AdminQuestionController에 둔다. 공통 `/api/v1/admin`·`/api/v1/admin/**` 보안 경로 검사와 유스케이스의 현재 ADMIN 재확인을 함께 적용한다([권한 계약](../question/README.md#가족-권한과-의존성)). (고침 #31: PR #163 관리자 공통 경로와 별도 컨트롤러 적용) 이 폴더에서 질문 CRUD를 다시 정의하지 않는다.

인증: 로그인·`ADMIN` 역할 검사는 member/security와 맞춘다. 관리자 전용 경로 테스트는 #14-S8이 예고한 대로 경로가 생길 때 요청 전체로 확인한다.

## 관리자 페이지 단계

- 신고 관리·회원 조회 → 가입·첫 기록 집계 → 반려동물 등록·프로필 사진 오류 수집 및 조회 순서로 진행한다. (#645)
- 엽서 판매 운영 조회는 우체통·판매 일정에 맞춘 별도 범위다.

## 아직 정하지 않은 것

- 엽서 판매의 데이터 소유 도메인(postcard / admin 패키지 여부). 신고는 `report` 도메인이 맡는다([report README](../report/README.md#정한-것)). (고침 #112)
- 관리자 계정·역할 부여 API의 방식은 member 담당과 별도로 정한다.
