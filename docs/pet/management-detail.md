# 반려동물 관리 상세 조회

관련 이슈 [#85](https://github.com/likelion-backendschool-9th/pawmento/issues/85). 화면 공통 계약은 [반려동물 관리](frontend-management.md)를 따른다.

## 상세 조회 (#85-R3)
관리 대상은 서버 상세로 확인하며 목록 캐시나 로컬 데모의 존재만으로 접근을 허용하지 않는다.

#85-S6 상세·접근 실패 [테스트]
- When 관리 상세 경로로 직접 진입하거나 새로고침한다
- Then GET `/api/v1/pets/{petId}`로 상세를 조회하고 로딩 완료 전 수정 폼을 오래된 데이터로 채우지 않는다
- When 403 또는 404를 받는다
- Then 각각 접근 불가·대상 없음으로 안내하고 수정·모드 저장을 허용하지 않는다
- Then 로컬에 같은 ID/이름이 있어도 서버 실패를 우회하지 않는다
- 다른 petId의 늦은 응답으로 현재 상세를 덮지 않는다.

## 범위 밖

- 쓰기 흐름은 [프로필 수정](profile-form.md), [모드 변경](mode-management.md), [프로필 제거](profile-removal.md)를 따른다.

## 작업 순서

1. 서버 관리 상세 진입 경계를 정한다.
2. 목록 카드의 ‘프로필 보기’ 링크와 서버 상세 조회를 연결한다.

## 정한 것

- 서버 상세 경로는 `/pets/manage/[managedPetId]`다. 기존 `/pets/[petId]` 하위의 데모 기반 경계를 피해 서버 ID의 직접 진입과 새로고침을 지원한다. [인증 담당 합의](https://github.com/likelion-backendschool-9th/pawmento/issues/85#issuecomment-7014735021)
- 목록 카드의 기존 아이콘 자리를 진입점으로 쓰고 접근성 이름을 ‘프로필 보기’로 둔다.

## 가정

- 상세 접근은 서버 응답에 따르며, 화면 정보는 [공통 디자인 기준](frontend-management.md#디자인-준수)을 따른다.

## 참고

- [상세 연결 PR #211](https://github.com/likelion-backendschool-9th/pawmento/pull/211) · [출생 정보 표시](birth-year-display.md)
