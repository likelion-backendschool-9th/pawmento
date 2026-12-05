# admin

운영자 화면·API의 담당 경계와 기능별 계획을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#45](https://github.com/likelion-backendschool-9th/pawmento/issues/45) | 설계 골격(이 README) | 이 문서 |
| [#92](https://github.com/likelion-backendschool-9th/pawmento/issues/92) | 신고 목록·상세·처리 계약 | [신고 관리 계획](report-management.md) |
| [#645](https://github.com/likelion-backendschool-9th/pawmento/issues/645) | 관리자 페이지 운영 조회와 가입·활성 현황 | [관리자 운영 계획](operations.md) · [데모·백엔드 검증 계획](operations-demo.md) |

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
