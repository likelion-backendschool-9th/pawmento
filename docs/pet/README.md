# pet

반려동물 등록·관리·모드에서 정한 것, 다른 도메인이 pet을 쓰는 방법, 아직 정하지 않은 것을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#45](https://github.com/likelion-backendschool-9th/pawmento/issues/45) | 설계 문서 작업(반려동물 본문 + 마이·관리자 골격) | 이 README, [manage.md](manage.md), [admin](../admin/README.md), [mypage](../mypage/README.md) |
| [#85](https://github.com/likelion-backendschool-9th/pawmento/issues/85) | 반려동물 관리 화면 | [공통 계약](management-screen-contract.md) · [목록·상세](management-screen-list.md) · [등록·수정](management-screen-form.md) · [모드 변경](management-screen-mode.md) · [프로필 제거](management-screen-removal.md) |
| [#516](https://github.com/likelion-backendschool-9th/pawmento/issues/516) | 동물 종류 선택·직접 입력과 품종 제거 | [동물 종류 선택](species-selection.md) |
| [#46](https://github.com/likelion-backendschool-9th/pawmento/issues/46) | 반려동물 등록·관리(MVP, **백엔드 API**) | [manage.md](manage.md) |
| [#178](https://github.com/likelion-backendschool-9th/pawmento/issues/178) | 반려동물 출생 연도 입력·연도 기준 나이 조회 | [birth-year-and-age.md](birth-year-and-age.md) |
| [#253](https://github.com/likelion-backendschool-9th/pawmento/issues/253) | 반려동물 관리 목록·상세의 출생 연도와 나이 표시 | [birth-year-display.md](birth-year-display.md) |
| [#315](https://github.com/likelion-backendschool-9th/pawmento/issues/315) | 반려동물 등록·수정 화면의 출생 정보 입력 | [birth-month.md](birth-month.md#7-등록수정-폼의-요청과-상태-315) |
| [#346](https://github.com/likelion-backendschool-9th/pawmento/issues/346) | 반려동물 출생 정보의 연·월 정밀도 | [birth-month.md](birth-month.md) |
| [#72](https://github.com/likelion-backendschool-9th/pawmento/issues/72) | pet 예외의 공통 기본 예외 전환 계획 | [exception-migration.md](exception-migration.md) |
| [#130](https://github.com/likelion-backendschool-9th/pawmento/issues/130) | 반려동물 프로필 사진 연결·조회·교체·제거 | [profile-photo.md](profile-photo.md) |
| [#627](https://github.com/likelion-backendschool-9th/pawmento/issues/627) | 반려동물 등록 시 프로필 사진 필수 및 등록 후 사진 유지 | [profile-photo.md](profile-photo.md#627-프로필-사진-필수-등록-및-유지) |
| [#626](https://github.com/likelion-backendschool-9th/pawmento/issues/626) | 계정별 마지막 아이 복원·0마리 최초 설정·실제 홈 연결 계획 | [home-entry.md](home-entry.md) |
| [#708](https://github.com/likelion-backendschool-9th/pawmento/issues/708) | 마지막 반려동물 제거 경고와 완료 후 이동 | [제거 경고](last-pet-removal-warning.md) |
| [#870](https://github.com/likelion-backendschool-9th/pawmento/issues/870) | 관리 카드의 삭제 버튼에 제거 흐름 연결 | [프로필 제거](management-screen-removal.md#관리-카드에서-제거-870) |
| [#888](https://github.com/likelion-backendschool-9th/pawmento/issues/888) | 첫 반려동물 등록에서 시작 모드 선택 | [시작 모드 선택](start-mode.md) |

## 도메인 담당이 쓰는 방법

### 소유·모드 확인

인증은 [member](../member/README.md)가 “누가 로그인했는가”만 알려 준다. “이 반려동물이 그 회원의 것인가”, “현재 모드는 무엇인가”는 pet 도메인이 확인한다. (#46)

다른 도메인(question, diary, map 등)은 pet 패키지 내부나 JPA를 직접 쓰지 않고, pet의 **입력 포트**만 부른다. 가족 멤버십(OWNER/FAMILY) 포트는 가족 담당과 맞춰 후속으로 연다 (고침 #133: 역할은 OWNER·FAMILY 둘. [가족 계획](../family/membership.md)). 1차(#46)는 소유자(`ownerMemberId`) 기준이다.

### 모드

모드는 `ACTIVE` | `GARDEN`이다. 질문 배정·화면 톤은 이 값을 따른다. 전환은 **소유자가 반려동물 관리에서만** 하며, 헤더의 아이 선택은 저장된 모드를 불러올 뿐 바꾸지 않는다. (#46, 앱 데모·디자인 토큰) 첫 등록에서는 보호자가 시작 모드를 골라 등록과 함께 저장한다. (고침 #888: 데모의 첫 등록처럼 시작 공간을 고름)

## 정한 것

- 패키지는 `com.pawmento.pet`이고 [백엔드 구조](../backend-architecture.md)의 헥사고날을 따른다. 도메인 객체는 순수 자바(Spring·JPA·웹 DTO import 없음). 샘플 `com.pawmento.record`는 쓰지 않는다. (#46)
- 삭제 시 연관 기록 여부는 pet 출력 포트 `HasPetRecordsPort`로 확인한다. diary 등 실제 기록 도메인이 어댑터로 연결한다. (#46)
- API 경로는 `/api/v1/pets…`이다. 컨트롤러에는 `/pets`만 쓰고 `/api/v1`은 `WebConfig`가 붙인다. (#22, #46)
- 로그인 회원 id는 `@LoginMember`로 받아 Command·Query의 `memberId`로 넘긴다. (#14, #46)
- MVP 범위는 **등록과 관리**까지다. 실소유 인증·인가는 범위 밖이다. (회의 2026-11-16)
- 이름이 같아도 가입할 수 있고, **태그로 구분**한다. (회의 2026-11-16) 태그 생성 규칙은 [manage.md](manage.md) 가정을 팀 확인 후 확정한다.
- 가족이 있으면 가장 먼저 가족이 된 회원이 소유권을 이어받고 프로필과 기록은 보존된다. 가족이 없고 기록이 있으면 409 `CONFLICT`로 거절한다. 보관·내보내기는 미정. (#46, #133)
- 생일은 Asia/Seoul 기준 오늘보다 뒤면 거절한다. (#46)
- 신규 반려동물은 검증된 프로필 사진 한 장과 함께 등록하며, 등록 후 사진을 교체할 수 있다. 사진만 제거하는 기능은 종료한다. (고침 #627: 모든 서버 프로필에 사진 필수) `PET_PROFILE`은 기존 IMAGE 정책을 적용하고 GPS 후보를 생성하지 않는다. [#130 계획](profile-photo.md#정한-것)
- 예외는 [공통 예외 문서](../backend-exceptions.md)의 기본 예외를 상속하고 `GlobalExceptionHandler`로 연결한다. pet 전환 범위와 작은 작업 단위는 [#72 계획](exception-migration.md)을 따른다. (고침 #72: #62로 결정된 처리 방식을 미정 항목에서 구분)
- 회원별 마지막 선택은 pet이 `pet_selection`에 저장하고 기기 간에 복원한다. 반려동물 전역 대표 지정과 다르다. `GET /api/v1/pets/selection`은 본인의 `{petId, version}`을 반환하고, 접근을 잃은 아이는 `petId=null`로 숨긴다. `PUT`은 `{petId, version}`을 받아 현재 소유·가족 접근을 확인한 뒤 본인 설정만 바꾼다. 동시 변경은 예상 version으로 비교해 오래된 요청을 409로 거부하고 자동으로 다시 보내지 않는다. [#626 계획](home-entry.md) (#647)

## 데이터 구조 요약

`pet` 테이블(제안, 상세는 [manage.md](manage.md))

| 컬럼 | 설명 |
| --- | --- |
| `id` | 반려동물 id |
| `owner_member_id` | 소유자 회원 id |
| `name` | 이름 1~20자 |
| `tag` | 이름 중복 구분용 태그 |
| `species` | [동물 유형 목록](species-selection.md#프론트-데모와-선택지)의 기본 코드 18개, 직접 입력을 위한 `CUSTOM`, 기존 `OTHER`. 등록·수정에서 기본 코드 18개와 `CUSTOM`을 지정할 수 있다. 기존 `OTHER`는 그대로 조회할 수 있다. (고침 #551: 종류 선택과 직접 입력의 쓰기 지원) |
| `custom_species_name` | `CUSTOM`일 때 보관하는 한 줄의 동물 이름(최대 100자). 다른 코드에서는 NULL |
| `birthday` | 생일(DATE). 비어 있을 수 있음 |
| `profile_photo_asset_id` | 프로필 사진 자산 ID. 출시 전 명시적인 스키마 변경으로 `NOT NULL`을 적용한다. (고침 #627: 사진 없는 프로필 저장 방지) |
| `mode` | `ACTIVE` / `GARDEN` |
| `created_at`, `updated_at` | 시각 |
| `version` | 동시 수정 충돌용(낙관적 잠금). 이름 수정과 모드 변경이 겹치면 409 (#46, PR #48) |

- 기존 DB의 `pets.breed`는 API·데모의 품종 사용 종료 배포를 확인한 뒤 #516-S3 스키마 변경으로 제거한다. (고침 #594: 기존 품종 컬럼 제거)

`pet_selection` 테이블(#647)

| 컬럼 | 설명 |
| --- | --- |
| `member_id` | 회원 id(PK). 회원 하드 삭제 시 함께 삭제 |
| `pet_id` | 마지막으로 고른 반려동물 id. 아이 삭제 시 NULL |
| `version` | 선택 충돌 확인용(낙관적 잠금, 0 이상) |

## 아직 정하지 않은 것

- 태그 자동 생성 규칙(형식·유니크 범위: 전역 vs 소유자 단위) — 가정은 소유자+tag
- 홈 집계 계약은 [#626 계획](home-entry.md)의 담당 리뷰에서 확정한다.
- 가족 멤버십·역할 입력 포트의 최종 위치와 시그니처(question/diary #30 설계가 기대)
- 기록이 있는 프로필의 보관·내보내기
- pet 예외 전환의 공용 아키텍처 검사 변경 범위 — [#72 계획의 Q2](exception-migration.md#질문)에서 합의한다. 삭제 불가의 애플리케이션 분류와 기본 예외 4종 사용은 [확인된 결정](exception-migration.md#확인된-결정)을 따른다.
