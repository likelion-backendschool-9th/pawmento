# 일상 홈 집계와 정원 나비 기억

관련 이슈: [#692](https://github.com/likelion-backendschool-9th/pawmento/issues/692) (상위 [#85](https://github.com/likelion-backendschool-9th/pawmento/issues/85)). 홈 진입과 화면 범위는 [로그인 후 반려동물 복원과 홈 연결](../pet/home-entry.md#실제-홈-데이터와-디자인)(#626)을 따르고, 이 문서는 그 계획의 "홈 집계의 API 공백과 제안"을 확정하는 계약이다. 이 문서는 #626-S6·S7을 아래 시나리오로 나눠 확인한다.

## 한눈에
- 끝나면: 일상 홈은 서버가 계산한 다이어리 건수·대표 사진 3개·지난 오늘 3개와 현재 질문·내 답변을 카드별로 보여 준다. 정원 나비를 누르면 그 아이의 다이어리나 질문 답변 하나를 무작위로 꺼내 보여 준다.
- 결정 필요: 없음
- 규모: 4단계

## 1. 일상 홈의 다이어리 요약 (#692-R1)
일상 홈은 다이어리 건수, 대표 사진 기록, 지난 오늘을 다이어리 요약 API 하나로 읽는다. 프론트가 전체 이력을 내려받아 세거나 거르지 않는다.

`GET /api/v1/diaries/summary?petId={petId}` — diary가 소유한다. 다른 다이어리 API처럼 `petId`는 쿼리로 받는다.

```json
{
  "petId": 7,
  "today": "2026-12-05",
  "count": 42,
  "photos": [
    { "diaryId": 31, "title": "첫 눈", "recordedDate": "2026-12-01",
      "thumbnailUrl": "/api/v1/diaries/31/attachments/88/thumbnail?petId=7" }
  ],
  "onThisDay": [
    { "diaryId": 9, "title": "공원 산책", "recordedDate": "2024-12-05", "yearsAgo": 2,
      "thumbnailUrl": null }
  ]
}
```

| 필드 | 규칙 |
| --- | --- |
| `today` | 서버의 한국 날짜(`Asia/Seoul`, 운영 `Clock`). `onThisDay`의 기준이고, 화면은 이 값을 기기 날짜 대신 쓴다 |
| `count` | 그 아이의 모든 다이어리 수. 가족이 쓴 글과 가족에서 나간 회원의 글을 포함한다(다이어리 목록과 같은 범위). 질문 답변은 더하지 않는다 |
| `photos` | 읽을 수 있는 이미지 첨부가 하나 이상 있는 다이어리 중 `recordedDate DESC, diaryId DESC`로 최대 3개. 대표 사진은 그 다이어리의 첨부 순서에서 처음 나오는 사용 가능한 이미지다 |
| `onThisDay` | `today`와 월·일이 같고 연도가 이전인 다이어리를 `recordedDate DESC, diaryId DESC`로 최대 3개. `yearsAgo`는 연도 차이다. 사진이 없으면 `thumbnailUrl`이 `null`이다 |
| `thumbnailUrl` | 다이어리 상세의 첨부와 같은 인증 썸네일 경로. 원본 경로·음성·여러 장의 첨부는 넣지 않는다 |

- 응답에 위치 좌표·장소 이름·GPS 동의·지도 핀을 넣지 않는다. 본문도 넣지 않는다.
- 0건이면 `count: 0`, `photos: []`, `onThisDay: []`이고 200이다. 실패는 HTTP 오류로만 나타나므로 화면이 0건과 실패를 헷갈리지 않는다.
- 오류는 다이어리 목록과 같다. 로그인하지 않으면 401, 현재 가족이 아니면 다이어리 목록과 같은 거절(403·404), 쿼리 형식이 틀리면 400 `VALIDATION`이다.

#692-S1 정상 [테스트]
- Given 오늘은 2026-12-05다. 아이 P의 다이어리는 아래 6개뿐이다
  - OWNER A: 2026-12-01(사진), 2026-11-20(사진), 2025-12-05(사진), 2024-12-05(음성만)
  - FAMILY B: 2026-12-03(사진), 2026-10-01(첨부 없음)
- When  B가 `GET /api/v1/diaries/summary?petId=P`
- Then  200, `today: "2026-12-05"`, `count: 6`이다
- Then  `photos`는 2026-12-03, 2026-12-01, 2026-11-20 순서이고 각 썸네일은 첫 사용 가능 이미지다. 사진이 있는 2025-12-05는 넷째라 빠진다
- Then  `onThisDay`는 2025-12-05, 2024-12-05 순서이고 `yearsAgo`가 1, 2다. 2025-12-05는 썸네일이 있고 음성만 있는 2024-12-05는 `thumbnailUrl: null`이다
- Then  응답 어디에도 `latitude`·`longitude`·`placeName`·`content`가 없다

#692-S2 0건과 거절 [테스트]
- Given 다이어리가 없는 아이 Q, 가족이 아닌 회원 C
- When  Q의 OWNER가 요약을 부른다
- Then  200, `count: 0`, `photos: []`, `onThisDay: []`
- When  C가 P의 요약을 부른다
- Then  다이어리 목록과 같은 거절 상태이고 건수·제목이 응답에 없다

#692-S3 [경계] 날짜 경계 [테스트]
- Given 서버 시각이 2026-12-04T15:00:00Z(한국 12-05 00:00)다
- Then  `today`는 2026-12-05이고 지난 오늘은 12-05 기록이다
- Given 2024-02-29 다이어리가 있다
- Then  2026-02-28에는 지난 오늘에 나오지 않는다(월·일이 같은 날만)

## 2. 일상 홈의 질문 카드 (#692-R2)
일상 홈의 오늘의 질문 카드는 기존 질문 GET API만 쓴다. 새 서버 API를 만들지 않는다.

- 현재 질문: `GET /api/v1/questions/prompts/current?petId=` — 배정 전이면 `prompt: null`이다. 홈은 `POST /questions/prompts/current`(배정)를 부르지 않고, 질문 화면으로 가는 CTA만 보인다. 지금 프론트 `createQuestionReadApi().current()`는 비어 있으면 POST하므로, 홈은 GET만 하는 함수를 따로 쓴다.
- 내 답변: 질문이 있으면 `GET /api/v1/questions/answers?petId=&promptId=&authorMemberId={내 id}&size=1`. 가족의 답변은 홈에 넣지 않고 상세 화면에서 본다. 미리보기 글자 수와 말줄임은 화면이 정한다.

#692-S4 질문 카드 [테스트]
- Given 현재 질문이 배정되지 않은 아이
- When  일상 홈을 연다
- Then  `GET …/prompts/current` 1번만 부르고 POST는 0번이며, 카드에 질문 화면으로 가는 CTA가 있다
- Given 질문이 배정됐고 가족 B만 답했다
- Then  답변 요청에 `authorMemberId`가 요청한 회원 A이고 카드에 A의 답변이 없다는 안내가 보인다

## 3. 카드별 상태 (#692-R3)
일상 홈은 카드마다 불러오기·빈 상태·실패를 따로 보인다. 다이어리 요약과 질문은 서로 다른 요청이라 한쪽 실패가 다른 카드를 숨기지 않는다.

#692-S5 일부 실패 [테스트]
- Given 다이어리 요약은 503, 현재 질문은 200이다
- Then  다이어리 카드들은 실패와 다시 시도를 보이고 "기록 없음"이나 0건으로 보이지 않는다
- Then  질문 카드는 정상으로 보인다
- When  아이나 계정이 바뀐 뒤 이전 요약 응답이 늦게 온다
- Then  새 아이의 카드에 이전 값이 나오지 않는다

## 4. 정원 나비의 무작위 기억 (#692-R4)
정원에서 나비를 누르면 그 아이의 다이어리와 질문 답변 중 하나를 고르게 무작위로 골라 최소 미리보기를 보여 준다. 일상 홈은 이 API를 부르지 않는다(#626 사용자 결정).

`GET /api/v1/garden/memories/random?petId={petId}&excludeType={DIARY|QUESTION_ANSWER}&excludeId={id}` — 새 `garden` 패키지가 소유한다([정한 것](#정한-것)). `exclude…`는 선택이고 둘 다 있어야 한다.

```json
{
  "candidates": 5,
  "memory": {
    "type": "QUESTION_ANSWER",
    "id": 44,
    "mode": "ACTIVE",
    "title": "요즘 우리 아이가 가장 좋아하는 놀이는 무엇인가요?",
    "excerpt": "공을 던지면 끝까지 물고 와요…",
    "authorName": "보리 언니",
    "date": "2025-04-03",
    "thumbnailUrl": "/api/v1/questions/answers/44/attachments/90/thumbnail?petId=7",
    "hasAudio": false
  }
}
```

| 필드 | 규칙 |
| --- | --- |
| 후보 | 그 아이의 모든 다이어리와 모든 모드(ACTIVE·GARDEN)의 질문 답변. 다이어리 목록·답변 목록과 같은 가족 읽기 범위다 |
| 고르기 | 후보 하나하나가 같은 확률이다(다이어리와 답변을 반씩 나누지 않음). `exclude…`가 가리키는 항목은 후보가 2개 이상일 때만 뺀다 |
| `candidates` | 제외 전 후보 수. 0이면 `memory: null`이고 200이다. 1이면 제외를 무시하고 그 하나를 준다 |
| `type`·`id` | `DIARY`면 다이어리 ID, `QUESTION_ANSWER`면 답변 ID. 화면은 이것으로 기존 상세 경로(`/pets/{petId}/diary/{id}`, `/pets/{petId}/questions/answers/{id}`)를 만든다 |
| `mode` | 질문 답변만 그 질문의 모드, 다이어리는 `null` |
| `title` | 다이어리는 제목, 답변은 배정 당시 질문 스냅샷 |
| `excerpt` | 본문·답변 앞부분 최대 120자. 넘으면 자르고 `…`를 붙인다 |
| `authorName` | 작성 당시 이름 스냅샷. 탈퇴 대기·삭제된 작성자는 기존 문구 "탈퇴한 회원입니다" |
| `date` | 다이어리는 `recordedDate`, 답변은 `answeredDate` |
| `thumbnailUrl` | 첫 사용 가능 이미지의 인증 썸네일 경로, 없으면 `null`. 원본·여러 장은 넣지 않는다 |
| `hasAudio` | 사용 가능한 음성 첨부가 있는지. 화면은 자동 재생하지 않고 상세에서 듣게 한다 |

- 위치 좌표·장소 이름·GPS 동의·지도 핀은 넣지 않는다. 데모 기록을 섞지 않는다.
- 오류는 다이어리·질문 목록과 같다(401, 가족이 아니면 같은 거절, 형식 오류 400 `VALIDATION`). `excludeType`과 `excludeId` 중 하나만 오면 400이다.
- 후보를 센 뒤 고른 항목이 그 사이에 지워졌으면 후보를 한 번 다시 읽어 고른다. 그래도 없으면 `memory: null`이다.

#692-S6 정상 [테스트]
- Given 아이 P에 다이어리 2개(하나는 사진·음성 첨부)와 ACTIVE 답변 1개, GARDEN 답변 1개가 있고, 무작위 값을 고정한 테스트 시계·난수를 쓴다
- When  FAMILY B가 `GET /api/v1/garden/memories/random?petId=P`
- Then  200, `candidates: 4`이고 고정한 순번의 항목이 위 필드 규칙대로 온다
- Then  사진 있는 다이어리는 `thumbnailUrl`이 썸네일 경로이고 `hasAudio: true`다
- Then  응답에 `latitude`·`longitude`·`placeName`이 없다

#692-S7 후보 0·1개와 제외 [테스트]
- Given 기록이 없는 아이
- Then  200, `candidates: 0`, `memory: null`
- Given 다이어리 1개뿐인 아이
- When  `excludeType=DIARY&excludeId={그 다이어리}`로 부른다
- Then  그 다이어리를 준다
- Given 후보가 2개 이상이다
- When  방금 받은 항목을 제외해 다시 부른다
- Then  다른 항목을 준다

#692-S8 [권한] 가족 범위 [테스트]
- Given 가족이 아닌 회원 C, 가족에서 나간 회원 D, 다른 아이 Q의 기록
- Then  C·D의 요청은 다이어리 목록과 같은 거절이다
- Then  P의 결과에 Q의 기록이 나오지 않는다

#692-S9 화면 [테스트]
- Then  일상(ACTIVE) 홈은 이 API를 부르지 않는다
- Then  나비를 누르면 한 번 부르고, 받은 항목을 다음 요청의 `exclude…`로 보낸다
- Then  아이·모드·계정이 바뀐 뒤 늦게 온 응답은 모달에 쓰지 않는다
- Then  `memory: null`이면 빈 기억 안내를 보이고, 실패면 다시 시도를 보인다

## 소유와 호출 경계
- 다이어리 요약은 diary가 끝까지 처리한다. 새 입력 포트 `GetDiarySummaryUseCase`(`GetDiarySummaryQuery(memberId, petId)` → `GetDiarySummaryResult`)와 컨트롤러 메서드 하나를 둔다. 가족 확인은 지금 다이어리 목록과 같은 접근 확인을 쓴다.
- 대표 사진과 지난 오늘의 썸네일은 diary의 첨부 표만으로 정할 수 없다. diary는 첨부를 `(diaryId, assetId, sortOrder)`로만 저장하고, 이미지인지·사용 가능한지는 기존 출력 포트 `DiaryMediaPort.metadata(petId, assetIds)`(→ `diary/adapter/out/media/DiaryMediaAdapter` → media `LoadMediaAttachmentsUseCase`)로 안다. 그래서 이렇게 고른다.
  - `photos`: 첨부가 있는 다이어리를 `recordedDate DESC, diaryId DESC`로 20개씩 읽고, 그 묶음의 모든 첨부 ID로 `metadata()`를 한 번 부른다. 다이어리마다 첨부 순서에서 처음 나오는 사용 가능한 이미지를 대표로 삼고, 3개가 차면 멈춘다. 차지 않으면 다음 20개로 넘어간다. 아이 하나의 첨부를 한 번에 모두 읽지 않는다.
  - `onThisDay`: 고른 다이어리 최대 3개의 첨부로 `metadata()`를 한 번 부른다.
  - media에 새 입력 포트를 만들지 않는다.
- 정원 무작위 기억은 `garden`의 조정 서비스가 자기 출력 포트와 `garden/adapter/out/diary`·`garden/adapter/out/question` 어댑터를 거쳐 아래 입력 포트만 부른다. diary·question의 JPA 엔티티·리포지토리를 직접 읽지 않는다. 각 포트는 요청 회원의 가족 접근을 스스로 확인한다.
  - diary: `ListDiaryMemoryIdsUseCase`(`ListDiaryMemoryIdsQuery(memberId, petId)` → 후보 다이어리 ID 목록), `GetDiaryMemoryUseCase`(`GetDiaryMemoryQuery(memberId, petId, diaryId)` → 미리보기 결과, 없으면 비어 있음)
  - question: `ListQuestionAnswerMemoryIdsUseCase`, `GetQuestionAnswerMemoryUseCase`(같은 모양, 모든 모드의 답변)
  - 무작위 값은 출력 포트(예: `PickRandomIndexPort`)로 받아 테스트에서 고정한다.
- 썸네일 경로는 각 도메인의 기존 첨부 파일 API를 가리킨다. media에 새 포트를 만들지 않는다.

## 범위 밖
- 0마리 가드와 첫 시작 화면: #691(PR #694).
- 홈 디자인 연결과 팀 QA(#626-S8). 카드 배치·말줄임·빈 상태 문구는 디자인 연결 이슈에서 정한다.
- 일상 홈의 "문득 꺼내보는 기억" 카드와 일상 홈의 무작위 조회(#626 사용자 결정으로 없앰).
- 질문 배정·답변 작성, 업로드, 위치 요청, 음성 자동 재생. 홈은 읽기만 한다.
- 다이어리 텍스트 검색, 기간별 통계.

## 작업 순서
1. 이 계약 문서 리뷰. 승인되면 아래 단계를 서브 이슈로 나누고 서브 이슈 하나에 PR 하나를 올린다.
2. 다이어리 요약 API — S1, S2, S3
   - 파일: `diary/application/port/in/GetDiarySummary*`, `diary/application/service/GetDiarySummaryService`, 다이어리 출력 포트·영속성 어댑터의 건수·첨부 있는 다이어리 묶음·지난 오늘 쿼리, `diary/adapter/out/media/DiaryMediaAdapter`(기존 `metadata()` 재사용), `DiaryController`
   - 확인: `./gradlew test --tests '*DiarySummaryScenarioTest'`
3. 정원 무작위 기억 API — S6, S7, S8
   - 파일: diary·question의 `*MemoryIds*`·`*Memory*` 입력 포트와 서비스, `garden`의 `application/port/in`·`application/port/out`·`application/service`·`adapter/out/diary`·`adapter/out/question`·`adapter/in/web`. `HexagonalArchitectureTest`는 정한 도메인 목록(`List.of("member", "pet", "postcard", "family")`)만 검사하므로 그 목록에도 `garden`을 더한다
   - 확인: `./gradlew test --tests '*GardenMemoryScenarioTest'`
4. 프론트 연결 — S4, S5, S9
   - 파일: `features/pet` 일상 홈의 요약·질문 카드(GET 전용 현재 질문 함수 포함), `features/garden`의 정원 나비 모달·무작위 기억 조회 함수, `features/pet/components/GardenSky.tsx`(나비를 누르면 그 모달을 연다)
   - 옮길 것: 지금 `GardenSky.tsx`가 직접 그리는 기억 모달(`<dialog>`, `MediaPlayer`)과 기억 선택 코드(`features/pet/utils/gardenMemories.ts`의 `gardenMemories`·`anotherMemory`)를 `features/garden`으로 옮긴다. 옮긴 모달이 데모 세션은 지금처럼 데모 기록에서, 서버 세션은 무작위 기억 API로 기억을 고른다. `GardenSky.tsx`에는 하늘·나비 배치와 정원 첫 안내(`gardenGuide`)만 남겨 기존 모달과 새 모달이 함께 남지 않게 한다. 두 함수를 가져다 쓰는 테스트(`journal-demo-title-family`, `mobile-design`)의 import도 함께 고친다
   - 확인: `cd frontend && node --experimental-strip-types --test tests/<홈·정원 테스트>.test.ts`

## 정한 것
- 정원 무작위 기억은 새 패키지 `com.pawmento.garden`이 소유한다. 다이어리와 질문 답변을 함께 고르므로 두 도메인을 부르는 조정 계층이 필요하고, 한쪽 도메인 안에 두면 diary가 question의 기록을 고르는 모양이 된다. `garden`은 저장소를 두지 않고 diary·question의 입력 포트만 부른다. 이름이 `memory`가 아닌 이유는 PR #64에서 지운 샘플 `com.pawmento.memory`·`/memories`와 섞이지 않게 하기 위해서다([다이어리](../diary/README.md)). (#692)
- 정원 나비 모달과 무작위 기억 조회 함수는 프론트 `features/garden`에 둔다. 도메인 이름을 문서 폴더·백엔드 패키지·프론트 경로에서 같게 쓰는 [도메인 목록](../README.md#도메인-폴더) 규칙을 따른다. `GardenSky.tsx`는 `features/pet`에 그대로 둔다. 홈 화면(`HomeScreen`·`ServerHomeScreen`)이 아이의 모드로 일상 홈과 정원을 갈라 그리는 화면이라 pet 홈의 일부이고, 하늘·나비 배치와 정원 첫 안내만 맡고 기억 조회는 하지 않는다. 지금 `GardenSky.tsx` 안에 있는 기억 모달과 기억 선택 코드는 `features/garden`으로 옮겨, 데모·서버 세션 모두 그 모달 하나를 쓴다. 나비를 누르면 그 모달을 연다. (#692)

## 가정
- 홈 집계를 `GET /pets/{petId}/home` 하나로 모으지 않고 카드의 출처별로 나눈다. 하나로 모으면 카드 하나의 실패를 응답 안에서 따로 표시해야 하는데, 서비스가 예외를 잡아 바꾸지 않는 규칙([백엔드 구조](../backend-architecture.md))과 맞지 않는다. 나누면 실패가 요청 단위로 갈려 카드별 상태(#692-R3)가 그대로 나온다. 질문 카드는 기존 GET API로 충분하다.
- 경로는 기존 다이어리·질문 API처럼 `petId`를 쿼리로 받는다(`/diaries/summary?petId=`). `/pets/{petId}/…` 아래에 두면 pet이 다른 도메인 데이터를 소유하는 모양이 된다.
- 정원 무작위의 후보에는 두 모드의 질문 답변을 모두 넣는다. 정원은 지난 일상을 돌아보는 곳이라 ACTIVE 때 답변도 기억이고, 화면은 `mode`로 일상 질문·회상 질문을 구분한다.
- 무작위 후보 고르기는 기록 하나하나를 같은 확률로 한다. 다이어리와 답변 비율을 따로 맞추지 않는다.
- 아이의 모드가 ACTIVE여도 정원 API는 거절하지 않는다. 읽기 범위가 같고, 일상 홈이 부르지 않는 것은 화면 규칙이다.
- 2월 29일 기록은 2월 29일에만 지난 오늘에 나온다.

## 참고
- 다이어리 목록 정렬은 `recordedDate DESC, diaryId DESC`이고 인덱스 후보가 `(pet_id, recorded_date DESC, id DESC)`다([다이어리](../diary/README.md)). 지난 오늘은 월·일 조건이라 이 인덱스로 범위를 좁히지 못하고 아이 하나의 다이어리를 훑는다. 아이 하나의 기록 수는 많지 않아 구현에서 실행 계획만 확인한다.
- diary 첨부 표에는 첨부의 종류·상태가 없다. 다이어리 상세·목록도 `DiaryMediaPort.metadata()`로 media에서 종류·사용 가능 여부·썸네일 여부를 받아 붙인다. 이 포트는 여러 다이어리의 첨부 ID를 한 번에 받는다.
- 다이어리 상세 응답의 첨부 경로는 `available && thumbnail`일 때 `/api/v1/diaries/{diaryId}/attachments/{assetId}/thumbnail?petId=`다(`DiaryEntryResponse`). 질문 답변도 같은 조건에서 `/api/v1/questions/answers/{answerId}/attachments/{assetId}/thumbnail?petId=`다(`QuestionAnswerResponse`).
- 질문 답변의 작성자 이름은 가족 나가기 뒤에도 스냅샷으로 남고, 탈퇴 대기 작성자는 "탈퇴한 회원입니다"로 보인다([질문](../question/README.md)).
