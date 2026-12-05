# 반려동물 관리

[#85](https://github.com/likelion-backendschool-9th/pawmento/issues/85)의 관리 화면별 계약과 공통 경계를 모은다. HTTP 계약과 소유권은 [등록·관리 API](manage.md)를 따른다.

| 화면·기능 | 문서 | 요구사항과 시나리오 |
| --- | --- | --- |
| 목록 | [관리 목록](management-list.md) | #85-R1, S1~S3 |
| 등록·수정 | [등록과 프로필 수정](profile-form.md) | #85-R2·R4, S4·S5·S7·S8 |
| 상세 조회 | [관리 상세](management-detail.md) | #85-R3, S6 |
| 모드 변경 | [모드 변경](mode-management.md) | #85-R5, S9·S10·S19~S22 |
| 종류 입력 | [동물 종류 선택](species-selection.md) | #85-R7, S13~S18, #516-S1~S3, #614-S1 |
| 프로필 제거 | [프로필 제거](profile-removal.md) | #85-R8, S23~S29 |
| 출생 정보·사진·최초 설정 | [출생 정보](birth-month.md), [출생 정보 표시](birth-year-display.md), [프로필 사진](profile-photo.md), [홈 진입](home-entry.md) | 각 기능 문서 |

## 세션과 데이터 경계

- 공개 `useApp()`의 `account`와 `sessionSource`를 사용한다. HTTP 세션에서만 관리 요청을 시작하며 전환 전 계정이나 대상의 응답을 현재 화면에 반영하지 않는다. 이미 보낸 쓰기의 결과는 HTTP 계정으로 돌아간 뒤 조회한다. [인증·마이페이지 담당 합의](https://github.com/likelion-backendschool-9th/pawmento/issues/85#issuecomment-7014735021)
- 관리 화면은 전용 의존성을 쓴다. 마이페이지용 `listMine()`과 `PetSummary`를 확장하지 않는다. 관리 전용 의존성 연결 이후의 공용 provider·인증·라우팅 변경은 담당과 범위를 확인한다.
- 서버 ID는 화면에서 문자열로 취급한다. ID·태그·모드는 서버 값을 사용한다. HTTP 응답을 기존 `ApiError`와 `ApplicationError`로 변환하며 오류의 `code`·`message`는 [공통 예외 계약](exception-migration.md)을 따른다.
- 전역 반려동물 선택과 홈 연결은 [공통 HTTP 진입](../frontend-structure/server-entry.md)과 [홈 진입](home-entry.md)을 따른다.

## 디자인 준수

- [디자인 토큰과 접근성 기준](../Frontend/PawMento_Design_Tokens_Hexagonal.md), 실제 CSS·공통 버튼·입력·카드·아이콘을 기준으로 삼는다.
- 관리 화면의 구성이나 공용 스타일이 바뀌면 대상과 영향을 확인하고 기존 디자인 승인 기준에 따라 결정한다.

## 화면·데이터 경계 검증 (#85-R6)

마이페이지·데모·다른 도메인의 동작을 바꾸지 않으며 기존 공통 디자인을 사용한다.

#85-S11 담당·데이터 경계 [테스트]
- Given 마이페이지가 기존 pet 목록 포트/어댑터를 사용한다
- When 관리페이지 전용 상세·등록·수정·모드 의존성을 추가한다
- Then 기존 `features/pet/api/petApi.ts`의 `listMine()`·`PetSummary`·마이페이지 호출 결과를 바꾸지 않는다 (고침 #182: 구조 개편으로 바뀐 경로)
- Then 서버 저장 실패가 localStorage 저장으로 대체되지 않고, 관리페이지가 `workspace.savePet`·`changeMode`·`selectPet`로 서버 작업을 흉내 내지 않는다
- 공용 경계 수정은 해당 담당과 범위를 합의한 뒤에 한다.

#85-S12 화면·접근성 [직접]
- When 데스크톱과 모바일 폭에서 로딩/빈 목록/실패/긴 이름/폼/모드 확인 화면을 연다
- Then 기존 토큰·버튼·카드·타이포·Icon·이탈 확인을 재사용하고 포커스·라벨·오류 안내·busy 상태가 구분된다
- Then 키보드 조작이 가능하고 작은 화면에서 가로 넘침이나 고정 탐색의 본문 가림이 없다
- 등록·수정·모드 각 PR에서 실제 서버 로그인으로 저장 후 새로고침하여 결과를 확인한다. API mock/유스케이스 테스트만으로 실제 브라우저 연결까지 검증했다고 표시하지 않는다.

## 7. 동물 종류 자동완성과 선택지 확대 (#85-R7)

후보 18개, 직접 입력, 기존 데이터 읽기와 품종 제거는 [동물 종류 선택](species-selection.md)을 따른다. 이 절의 주소는 기존 문서와 이슈의 링크에서 사용한다.

## 8. 서버 프로필 삭제 (#85-R8)

가족 승계, 오류, 접근 무효화와 화면 검증은 [프로필 제거](profile-removal.md)를 따른다.

## 참고

- [pet 도메인 문서](README.md) · [검사 기준](../testing.md)
