# 정원

정원 모드 화면에서 그 아이의 지난 기록(다이어리·질문 답변)을 다시 꺼내 보는 기능을 모은다. `garden`은 저장소를 두지 않고 diary·question의 입력 포트만 부르는 조정 계층이다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#692](https://github.com/likelion-backendschool-9th/pawmento/issues/692) | 일상 홈 집계와 정원 나비 무작위 기억 API 계약 | [home-data.md](home-data.md) |
| [#720](https://github.com/likelion-backendschool-9th/pawmento/issues/720) | 정원 나비 무작위 기억 API(`GET /api/v1/garden/memories/random`) | [home-data.md §4](home-data.md#4-정원-나비의-무작위-기억-692-r4) |
| [#721](https://github.com/likelion-backendschool-9th/pawmento/issues/721) | 일상 홈 카드와 정원 나비 모달 화면 연결 | [home-data.md 작업 순서 4](home-data.md#작업-순서) |

## 정한 것

- 정원 무작위 기억은 `com.pawmento.garden`이 소유하고, diary·question의 JPA 엔티티·리포지토리를 읽지 않는다. 가족 접근 확인과 거절은 각 도메인의 입력 포트가 다이어리·답변 목록과 같게 한다. ([home-data.md 정한 것](home-data.md#정한-것), #692)
- 후보는 다이어리(id 오름차순) 다음 질문 답변(id 오름차순)으로 한 목록에 모으고, 순번은 출력 포트 `PickRandomIndexPort`로 고른다. 테스트는 이 포트를 고정해 정해진 후보를 받는다. (#720)
- 미리보기 본문(`excerpt`)은 글자(코드 포인트) 120개까지이고, 넘으면 자른 뒤 `…`를 붙인다. 자르기는 `garden` 도메인 한 곳에서 한다. (#720)
- 각 도메인은 사용 가능한 첨부의 `(assetId, type, thumbnail)`만 첨부 순서대로 넘긴다. 썸네일(첫 썸네일 있는 이미지)과 음성 유무는 `excerpt` 자르기처럼 `garden` 도메인 한 곳에서 고른다. 썸네일 경로는 `garden` 웹 어댑터가 그 도메인 상세의 첨부 경로와 같은 모양으로 만든다. (#720)
- 프론트의 정원 나비 모달과 무작위 기억 조회 함수는 `features/garden`에 둔다. (#692)

## 데이터 구조

저장하는 데이터가 없다. 후보와 미리보기는 요청마다 diary·question에서 읽는다.

## 아직 정하지 않은 것

없음.
