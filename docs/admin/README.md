# admin

운영자 화면·API의 담당 경계와 기능별 계획을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#45](https://github.com/likelion-backendschool-9th/pawmento/issues/45) | 설계 골격(이 README) | 이 문서 |
| [#92](https://github.com/likelion-backendschool-9th/pawmento/issues/92) | 신고 목록·상세·처리 계약 | [신고 관리 계획](report-management.md) |
| [#645](https://github.com/likelion-backendschool-9th/pawmento/issues/645) | 관리자 페이지 운영 조회와 가입·활성 현황 | [백엔드 구현 계획](operations.md) · [프론트엔드 구현 계획](operations-demo.md) · [화면·응답 대조표](operations-demo-data.md) |

## 구현 작업과 의존 관계

[PR #646](https://github.com/likelion-backendschool-9th/pawmento/pull/646)의 포함 범위를 연결한다. 조회 화면은 해당 API가 배포되어야 실제 모드에서 연다. 개발용 데모는 예시 데이터로 선행할 수 있다. 표의 링크에서 각 작업의 상태를 확인한다.

| 범위 | 백엔드 작업 | 프론트엔드 작업과 선행 계약 |
| --- | --- | --- |
| 공통 진입·데모 | 기존 member 세션·역할 계약 | [#744 데스크톱 공통 화면과 개발용 데모](https://github.com/likelion-backendschool-9th/pawmento/issues/744) |
| 신고 목록·상세·처리와 운영 현황 | [#92 목록·상세·처리 계약](https://github.com/likelion-backendschool-9th/pawmento/issues/92) · [#747 상태별 전체 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/747) | [#666 신고 목록](https://github.com/likelion-backendschool-9th/pawmento/issues/666) · [#745 상세](https://github.com/likelion-backendschool-9th/pawmento/issues/745) · [#746 처리·기각](https://github.com/likelion-backendschool-9th/pawmento/issues/746). 대상 API를 각각 연결한다. 현황 요약은 [#752 운영 현황](https://github.com/likelion-backendschool-9th/pawmento/issues/752)에서 연결한다. |
| 회원 조회 | [#665 기본 조회](https://github.com/likelion-backendschool-9th/pawmento/issues/665) · [#748 소유 수·관련 신고·조치](https://github.com/likelion-backendschool-9th/pawmento/issues/748) | [#749 회원 조회 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/749). 기본 조회를 먼저 연결한다. |
| 질문 관리 | [#31 기존 관리자 질문 API](https://github.com/likelion-backendschool-9th/pawmento/issues/31) | [#750 질문 관리 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/750) |
| 가입·첫 기록 | [#751 일별 집계 API](https://github.com/likelion-backendschool-9th/pawmento/issues/751) | [#752 그래프·운영 현황](https://github.com/likelion-backendschool-9th/pawmento/issues/752) |
| 등록·사진 오류 | [#753 단계별 결과 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/753) → [#754 오류 집계 API](https://github.com/likelion-backendschool-9th/pawmento/issues/754) | [#755 서비스 오류 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/755). 운영 현황의 오류 요약에도 같은 승인 집계를 사용한다. |
| 트래픽·기능 사용·리텐션 | [#757 이벤트 수신·서버 결과 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/757) → [#758 이용 집계 API](https://github.com/likelion-backendschool-9th/pawmento/issues/758) | [#756 브라우저 이벤트](https://github.com/likelion-backendschool-9th/pawmento/issues/756)는 수신 계약을 사용한다. [#759 이용 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/759)은 집계 API에 연결한다. |
| AI 사용량·엽서 분석 | [#760 작업·호출·이용 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/760) → [#761 AI·엽서 집계 API](https://github.com/likelion-backendschool-9th/pawmento/issues/761) | [#756 엽서 결과 이벤트](https://github.com/likelion-backendschool-9th/pawmento/issues/756)는 승인된 수신 계약을 사용한다. [#762 AI·엽서 분석 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/762)은 집계 API에 연결한다. |

서브 이슈마다 구현 PR 한 개를 연결한다. 가입 후 24시간 내 등록률, UTM·GA4, 전체 서비스 오류 검색·알림은 [후속 범위](operations.md#후속-범위)에서 추적한다.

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
