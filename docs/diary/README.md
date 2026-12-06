# diary

자유 일기와 달력에서 여러 이슈에 걸쳐 정한 것, 다른 도메인과의 경계, 아직 정하지 않은 것을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#30](https://github.com/likelion-backendschool-9th/pawmento/issues/30) | 다이어리·질문·미디어 설계 문서 작업 | [가족 다이어리 설계](family-diary.md) |
| [#32](https://github.com/likelion-backendschool-9th/pawmento/issues/32) | 가족 다이어리와 일기·달력 조회 | [가족 다이어리 설계](family-diary.md), [텍스트 CRUD](basic-crud.md), [목록·달력](list-calendar.md), [제목](title.md), [첨부](attachments.md), [이름 정리](naming-cleanup.md) |
| [#32](https://github.com/likelion-backendschool-9th/pawmento/issues/32), [#31](https://github.com/likelion-backendschool-9th/pawmento/issues/31), [#133](https://github.com/likelion-backendschool-9th/pawmento/issues/133) | 다이어리·질문의 가족 연동 | [가족 연동](family-integration.md) |
| [#44](https://github.com/likelion-backendschool-9th/pawmento/issues/44) | 다이어리 위치와 지도 핀 | [수동 위치와 지도 연동](location-preparation.md), [사진 위치 연동](../map/photo-location.md) |
| [#80](https://github.com/likelion-backendschool-9th/pawmento/issues/80) | 폐기한 기록 샘플 참조 정리 | [가족 다이어리 설계의 도메인 경계](family-diary.md#도메인-경계) |
| [#366](https://github.com/likelion-backendschool-9th/pawmento/issues/366) | 목록·상세·달력 화면 연결 | [frontend-read.md](frontend-read.md) |
| [#413](https://github.com/likelion-backendschool-9th/pawmento/issues/413) | 작성·수정·삭제 화면 연결 | [frontend-write.md](frontend-write.md) |
| [#423](https://github.com/likelion-backendschool-9th/pawmento/issues/423) | 사진·음성 업로드 화면 연결 | [frontend-attachments.md](frontend-attachments.md) |
| [#444](https://github.com/likelion-backendschool-9th/pawmento/issues/444) | 위치 동의·자동·수동 위치 화면 연결 | [frontend-location.md](frontend-location.md) |
| [#448](https://github.com/likelion-backendschool-9th/pawmento/issues/448) | 가족 다이어리 위치와 추억 지도 공유 | [가족 공동 조회](frontend-location.md#가족-공동-조회-정책과-백엔드-계획-448) |
| [#155](https://github.com/likelion-backendschool-9th/pawmento/issues/155), [#511](https://github.com/likelion-backendschool-9th/pawmento/issues/511) | 탈퇴한 작성자 표시와 30일 뒤 다이어리 지우기 | [withdrawn-author.md](withdrawn-author.md) |
| [#597](https://github.com/likelion-backendschool-9th/pawmento/issues/597) | 위치 동의 전체 철회와 다이어리 위치 파기 | [location-consent-revocation.md](location-consent-revocation.md) |
| [#678](https://github.com/likelion-backendschool-9th/pawmento/issues/678) | 사진 위치 자동 연결과 작성 화면 주소 표시 | [photo-location-auto.md](photo-location-auto.md) |
| [#692](https://github.com/likelion-backendschool-9th/pawmento/issues/692), [#719](https://github.com/likelion-backendschool-9th/pawmento/issues/719) | 일상 홈 다이어리 요약 API | [home-data.md](../garden/home-data.md#1-일상-홈의-다이어리-요약-692-r1) |
| [#802](https://github.com/likelion-backendschool-9th/pawmento/issues/802) | 관리자 첫 기록 집계용 작성자·최초 저장 시각 조회 | [activation-metrics.md](../admin/activation-metrics.md#담당-도메인과-확인할-계약) |

화면 기준은 [앱 데모 설계](../app-demo/full-demo.md)다.

## 정한 것

### 도메인 경계

| 도메인 | 맡는 것 |
| --- | --- |
| `diary` | 자유 일기의 서버 발급 ID, 반려동물·작성자, 제목·본문·기록 날짜, 접근 검사, 첨부 참조, CRUD·목록·월별 달력, 위치 쓰기 |
| `question` | 모드별 질문·가족 공통 진행·개별 답변. diary 행을 만들지 않고 따로 ID를 쓴다 |
| `media` | 파일 업로드·검증·저장·비공개 열람과 파일 정보 |
| `map` | diary의 일기 ID에 위치를 붙이고 핀을 조회한다. 일기 본문·첨부를 복제하지 않는다 |

- `diaryId`는 실제 diary 일기의 서버 발급 ID다. 질문 답변은 따로 `answerId`를 쓴다. 지도·엽서도 이 둘을 섞지 않는다. (#32, #80)
- PR #64에서 임시 `record`·`memory` 샘플과 `/records`·`/memories` API를 지웠다. 되살리거나 호환 API로 두지 않는다. (#80)
- 도메인 사이는 애플리케이션 포트로만 잇는다. 다른 도메인의 JPA 엔티티·리포지토리를 직접 쓰지 않는다. (#32)
- 관리자 첫 기록 집계(#751)에는 입력 포트 두 개로 일기 정보를 준다. `ListDiaryAuthorsUseCase`는 저장 시각(`created_at`)이 `[from, toExclusive)`인 일기의 작성자 id를, `FindFirstDiaryTimesUseCase`는 받은 작성자마다 남아 있는 일기 중 가장 이른 저장 시각을 준다(기간 이전 일기도 보고, 일기가 없는 작성자는 뺀다). 일기 삭제는 하드 삭제라 지우면 남은 일기로 다시 계산하고, 탈퇴 보관 중인 회원의 일기도 하드 삭제 전까지 포함한다. 두 포트는 권한을 검사하지 않고, 관리자 쪽이 부르기 전에 현재 ADMIN 역할을 확인한다([#645-R5](../admin/dashboard.md#645-r5-관리자-권한과-응답)). 날짜 경계와 1,000개씩 나눠 부르기도 관리자 쪽이 한다. (#802, 12/6 D-Gyun103님과 합의)

### 일기

- 같은 날짜에 일기를 여러 개 쓸 수 있다. ACTIVE·GARDEN 모드에서 같은 일기를 보고, 모드를 바꿔도 복제하거나 지우지 않는다. (#32)
- 제목은 필수다. 기존 무제목 일기는 조회하되 수정할 때 제목을 받는다. ([제목](title.md), #32-R7)
- 본문은 3,000자 이하이고, 본문이 없으면 READY 첨부가 하나 이상 있어야 한다. (#32)
- 미래 기록 날짜는 거부한다. '오늘'은 Asia/Seoul 기준이다. (#32)
- 수정·삭제는 `version`으로 충돌을 막는다. 삭제는 `version` 쿼리가 필수다. (#32)
- 질문 답변은 다이어리 목록·달력·첨부 집계에 넣지 않는다. (#31, #32)

### 권한과 작성자

- OWNER·FAMILY 모두 읽고 쓸 수 있다. 수정은 작성자 본인만 한다. 삭제는 작성자 본인과 소유주가 할 수 있고, 소유주가 지우면 첨부·지도 핀도 함께 정리한다. (PR #297, #133) 존재하는 반려동물의 비가족은 403, 없는 반려동물·일기는 404다. ([가족 연동](family-integration.md#권한-계약), #133)
- 작성자 이름은 쓸 때의 닉네임을 `author_name_snapshot`에 남긴다. 탈퇴 보관 30일 동안은 "탈퇴한 회원입니다"로 보이고, 하드 삭제 때 그 회원의 일기를 첨부 연결·위치와 함께 지운다. ([withdrawn-author.md](withdrawn-author.md), #155, #511)
- 관리자라는 이유로 개인 일기를 볼 수 없다. (#32)

### 첨부

- 사진·음성 녹음만 첨부한다. 파일 규칙은 [media](../media/README.md)를 따른다. (#32, #33)
- `attachmentIds`는 전체 교체 목록이다. 새 첨부는 본인이 올린 해당 반려동물의 `DIARY_ATTACHMENT` READY 파일만 받는다. 일기·첨부 행·media 참조 수는 같은 DB 트랜잭션에 저장한다. (#32, #33)

### 위치

- 위치는 일기 생성·수정 body의 `location: {mode: AUTO|MANUAL|NONE}`로만 쓴다. 생성에서 생략하면 NONE, 수정에서 생략하면 그대로 둔다. 따로 지도 위치 API를 두지 않는다. (#53, #44)
- diary가 권한을 확인한 뒤 map 입력 포트에 위치를 넘기고, 일기·첨부·map 행을 한 트랜잭션에 저장한다. 주소 조회는 저장 트랜잭션 전에 하고, 실패하면 주소 없이 좌표만 저장한다. (#53)
- AUTO는 위치 동의한 회원의 READY 사진 GPS 중 첫 유효 좌표를 쓴다. 동의 여부는 사진별이 아니라 회원 위치정보 동의로 정한다. ([photo-location-auto.md](photo-location-auto.md), #678)
- 일기 위치와 지도 핀은 같은 반려동물의 현재 가족에게 함께 보인다. ([가족 공동 조회](frontend-location.md#가족-공동-조회-정책과-백엔드-계획-448), #448)
- 위치를 쓰거나 네이버에 보내는 저장, 후보 주소 조회, 사진별 철회는 회원 위치 게이트 → 반려동물 게이트 순서로 잡고, 게이트 안에서 읽은 동의 세대를 전송·저장 직전에 다시 본다. 전체 철회를 처리 중인 작성자의 위치는 작성자·가족 모두에게 보이지 않는다. ([location-consent-revocation.md](location-consent-revocation.md), #776)
- 위치 동의 전체를 철회하면 일기·사진은 남기고, 철회 범위의 기존 위치·장소명·지도 핀을 지운다. 본인이 직접 입력한 MANUAL 위치도 지운다. 다시 동의해도 되살리지 않는다. ([location-consent-revocation.md](location-consent-revocation.md), #597)

## 데이터 구조 요약

`diary_entries` 테이블(상세는 [가족 다이어리 설계](family-diary.md#데이터-구조-제안))

| 컬럼 | 설명 |
| --- | --- |
| `id` | 일기 ID. 질문 답변 ID와 별개 |
| `pet_id` | 대상 반려동물. 만든 뒤 바꾸지 않는다 |
| `created_by`, `author_name_snapshot` | 작성자 회원 ID와 쓸 때의 닉네임 (#155) |
| `title` | 제목. 기존 일기만 비어 있을 수 있다 (#32-R7) |
| `content` | 본문, 최대 3,000자 |
| `recorded_date` | 사용자가 고른 기록 날짜 |
| `location_mode`, `location_latitude`, `location_longitude`, `location_place_name`, `location_source_asset_id`, `location_consent_revision` | 위치 모드와 좌표·장소명·근거 사진·동의 세대 (#44, #678) |
| `created_at`, `updated_at` | 서버 시각 |
| `version` | 동시 수정 충돌 확인용 |

인덱스: 목록·달력용 `(pet_id, recorded_date DESC, id DESC)`, 관리자 첫 기록 집계용 `(created_at, created_by)`·`(created_by, created_at)`(아이 범위가 아니라 전체 일기를 저장 시각으로 본다, #802).

`diary_attachments` 테이블: `diary_id`, `asset_id`, `sort_order`. 일기+파일, 일기+순서가 겹치지 않게 막는다. 파일 정보는 media가 갖는다.

## 아직 정하지 않은 것

- 소유주 이전 뒤 일기 쓰기·삭제와의 통합·경합 검증 범위 ([#32](https://github.com/likelion-backendschool-9th/pawmento/issues/32)에 남은 항목)
- 작성할 수 있는 과거 날짜의 범위
- 범위 밖으로 둔 것: 가족 공동 편집, 커뮤니티 공개, 음성 전사, 전문 검색, 휴지통 복원
