# 엽서 원본에 질문 답변 추가

관련 이슈: [#125](https://github.com/likelion-backendschool-9th/pawmento/issues/125) · 기반 계획: [정원 우체통 AI 엽서 생성](generate.md)(#103)

## 한눈에
- 끝나면: 정원 모드 반려동물의 소유자가 질문 답변 하나를 골라 `source: {"kind":"QUESTION_ANSWER","id":…}`로 엽서를 요청한다. 서버는 요청 때 질문 원문, 답변 글, 첫 사진을 복사해 일기와 같은 방식으로 그린다. 원본 답변을 지워도 엽서는 완성되고, 상세의 `source.kind`는 `QUESTION_ANSWER`다.
- 이번 범위: 서버 API까지. 프론트엔드 엽서 HTTP 연결은 [#129](https://github.com/likelion-backendschool-9th/pawmento/issues/129)에서 한다.
- 결정 필요: 없음
- 규모: 2단계

## 1. 질문 답변으로 요청 (#125-R1)
소유자가 질문 답변을 원본으로 고르면, 요청 시점의 질문 원문·답변 글·첫 사진을 복사한 엽서가 `PROCESSING`으로 저장되고 상세의 `source`가 `{"kind":"QUESTION_ANSWER","id":<답변 ID>}`다.

#125-S1 정상 [테스트]
- Given 회원 A의 반려동물 콩이(petId 10)가 `GARDEN` 모드다
- Given 콩이의 질문 "오늘 가장 좋아한 장소는?"에 답변 5번이 있고, 글 "공원 벤치 옆 낙엽 더미"와 사진 두 장(첨부 순서 31, 32)이 있다
- When  A가 `POST /api/v1/postcards?petId=10`에 `{"source":{"kind":"QUESTION_ANSWER","id":5},"consent":true}`를 보낸다
- Then  202와 `{"postcardId": 1, "status": "PROCESSING"}`을 받는다
- Then  `GET /api/v1/postcards/1?petId=10`이 `source: {"kind":"QUESTION_ANSWER","id":5}`를 돌려준다
- Then  같은 상세의 `text`가 `"공원 벤치 옆 낙엽 더미"`다
- Then  사진 31의 썸네일이 복사된다

#125-S2 실패: 그 아이의 답변이 아님 [테스트]
- Given 답변 6번이 A의 다른 반려동물 보리의 것이다
- When  A가 `petId=10`, `source: {"kind":"QUESTION_ANSWER","id":6}`으로 요청한다
- Then  404와 `code: "NOT_FOUND"`를 받는다
- Given 콩이의 일기 7번이 있고, 콩이의 답변 7번은 없다
- When  A가 `source: {"kind":"QUESTION_ANSWER","id":7}`로 요청한다
- Then  404를 받는다 (일기 ID와 답변 ID를 섞지 않는다, #115)
- Then  두 경우 모두 엽서 행, 사용 횟수, 복사한 사진 파일이 늘지 않는다
- 남의 반려동물(403)은 원본 종류와 상관없이 요청 서비스가 먼저 막는다 [테스트: PostcardScenarioTest #103-S2]

## 2. 복사본으로 그리기 (#125-R2)
생성 작업은 원본 답변을 다시 읽지 않고 요청 때 복사한 질문 원문·답변 글·첫 사진으로 그린다. 질문 원문 열이 생긴 뒤에도 이미 저장된 일기 엽서는 그대로 읽힌다.

#125-S3 원본 답변을 지운 뒤 완성 [테스트]
- Given #125-S1의 엽서가 `PROCESSING`이다
- Given 요청 뒤 답변 5번이 삭제됐다
- When  생성 작업이 한 번 돈다
- Then  가짜 생성기가 요청 때의 질문 "오늘 가장 좋아한 장소는?", 답변 글, 사진 31을 받는다
- Then  엽서가 `COMPLETED`가 되고 `source.kind`는 `QUESTION_ANSWER`로 남는다

#125-S4 프롬프트에 질문과 답변 [테스트]
- Given 생성 요청에 질문 "오늘 가장 좋아한 장소는?"과 3,000자 답변이 있다
- When  Cloudflare 어댑터가 프롬프트를 만든다
- Then  프롬프트에 질문 전체와 답변 앞 1,000자가 따로 들어간다
- Then  질문 답변 엽서의 프롬프트에는 일기 문구("owner's diary")가 들어가지 않는다

#125-S5 기존 일기 엽서 [테스트]
- Given `source_question` 열이 없던 스키마에 일기 엽서 1이 `COMPLETED`로 저장돼 있다
- When  새 엔티티로 서버가 떠서 열이 더해진다
- Then  엽서 1의 `source_question`은 `null`이다
- Then  `GET /api/v1/postcards/1?petId=10`과 목록이 열을 더하기 전과 같은 값을 돌려준다

## 범위 밖
- 프론트엔드 엽서 HTTP 연결, 기억 뽑기 화면: #129. 기억 뽑기는 일기만 뽑기로 정했고, 질문 답변 뽑기는 이 이슈가 머지된 뒤 후속 이슈에서 더한다
- 가족(소유자가 아닌 회원)의 엽서 요청: #103과 같이 소유자만 허용한다
- 엽서 그림 재료에서 품종 빼기: [#512](https://github.com/likelion-backendschool-9th/pawmento/issues/512). 이 이슈를 구현할 때 함께 진행한다
- 산책 원본(`WALK`): #126
- 사진 여러 장, 프로필 사진·추가 업로드: #127
- 질문 도메인의 권한·삭제 규칙 변경: 엽서는 [질문 문서](../question/README.md)의 읽기 규칙을 그대로 쓴다

## 작업 순서
1. 질문 답변 원본 요청과 복사 — #125-S1, #125-S2, #125-S3, #125-S5
   - 파일: `postcard/domain/PostcardSourceKind`, `Postcard`(질문 복사 필드), `PostcardJpaEntity`, `RequestPostcardRequest`(`@Pattern`에 `QUESTION_ANSWER`), `LoadPostcardSourcePort`·`PostcardSource`(질문 필드), `DiaryPostcardSourceAdapter`를 kind별로 고르는 구조로 바꾸고 새 `postcard/adapter/out/question/QuestionAnswerPostcardSourceAdapter` 추가(question `port/in`의 `GetQuestionAnswerUseCase`·`GetQuestionFileUseCase`만 호출. `adapter/out/persistence` 아래에는 두지 않는다), `PostcardImageRequest`·`ProcessPostcardWorkService`(질문 전달), `PostcardScenarioTest`·`PostcardWorkScenarioTest`·`PostcardSchemaUpgradeTest`
   - 파일: `docs/postcard/generate.md`. 아래 문장마다 `(고침 #125: 질문 답변 원본 추가)`를 붙인다
     - #103-S2 When: 400 목록에서 `QUESTION_ANSWER`를 빼고 `WALK`는 남긴다
     - API 절의 `source` 설명: `DIARY`와 `QUESTION_ANSWER`를 받는다. `id`는 kind에 따라 `diaryId` 또는 답변 ID다
     - 데이터 구조: `source_content`는 일기 글 또는 답변 글이다. `source_question` 행을 더한다. `text`는 원본 글 앞 200자다
     - 정한 것의 생성기 포트 재료: 질문 원문을 더한다
     - 범위 밖의 질문 답변 원본 항목을 지운다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.PostcardScenarioTest' --tests 'com.pawmento.postcard.PostcardWorkScenarioTest' --tests '*PostcardSchemaUpgradeTest'` (원격 Docker), `./gradlew test --tests '*HexagonalArchitectureTest' --tests '*QuestionArchitectureTest'` (로컬)
2. Cloudflare 프롬프트에 질문 넣기 — #125-S4
   - 파일: `postcard/adapter/out/ai/CloudflarePostcardImageAdapter`, `CloudflarePostcardImageAdapterTest`
   - 확인: `./gradlew test --tests '*CloudflarePostcardImageAdapterTest'`

## 가정
- 질문 원문은 새 열 `postcards.source_question`(300자 이하, null 가능)에 복사하고, 답변 글은 기존 `source_content`에 둔다. 일기 엽서는 `null`이다. 한 열에 이어 붙이면 상세 `text`에 질문이 섞이고 프롬프트에서 답변이 잘린다.
- 다른 반려동물의 답변은 404, 남의 반려동물은 403이다. 이슈 본문의 "다른 반려동물의 답변이나 남의 답변이면 일기와 같은 403·404"는 이 두 경우로 읽는다.
- 같은 아이의 다른 가족이 쓴 답변도 소유자가 엽서로 만들 수 있다. 일기와 같다. 엽서가 쓰는 `GetQuestionAnswerUseCase`는 작성자를 보지 않는다.
- 상세 `text`는 답변 글 앞 200자다. 질문 원문은 `text`에 넣지 않는다. 제목은 [#103 가정](generate.md#가정)의 고정 문구다.
- 프롬프트는 질문과 답변을 따로 넣는다. 질문은 최대 300자라 자르지 않고, 답변은 일기 글과 같이 앞 1,000자로 자른다.
- 사진이 없으면 아이 모습은 반려동물 종으로만 맞춘다. 품종은 쓰지 않는다(데모 기준).
- 첫 사진은 일기와 같은 조건으로 고른다. 첨부 순서에서 `type`이 `IMAGE`이고 `available`이며 `thumbnail`이 있는 첫 장이다.

## 참고
- 엽서 요청은 반려동물 소유를 먼저 확인한 뒤 원본을 읽는다(`RequestPostcardService.java:29-32`). 원본 종류 enum은 `DIARY` 하나이고(`PostcardSourceKind.java:3-6`), 웹 검증 `@Pattern(regexp = "DIARY")`가 다른 kind를 400으로 막는다(`RequestPostcardRequest.java:13-18`). 서비스는 kind로 어댑터를 고르지 않고 `LoadPostcardSourcePort` 하나를 부르며(`RequestPostcardService.java:27-58`), 구현은 `DiaryPostcardSourceAdapter`뿐이다(`DiaryPostcardSourceAdapter.java:4-18`).
- 원본 내용을 담는 `PostcardSource`는 글과 첫 사진 ID만 담는다(`PostcardSource.java:4`).
- 생성 작업은 원본을 다시 읽지 않고 복사한 `sourceContent`·`sourceNote`·종·복사 사진으로 생성기 요청을 만든다(`ProcessPostcardWorkService.java:71-75`). 품종 값도 함께 넘기지만, 데모 기준으로 반려동물은 종만 입력받아 비어 있다(`frontend/features/pet/components/PetIntroductionFields.tsx:53`).
- question은 다른 도메인이 부를 입력 포트로 `GetQuestionAnswerUseCase`(`GetQuestionAnswerUseCase.java:3-4`, 쿼리 `memberId, petId, answerId`는 `GetQuestionAnswerQuery.java:3`)와 `GetQuestionFileUseCase`(`GetQuestionFileQuery.java:3-4`, `thumbnail` 포함)를 제공한다.
- 답변 글은 공백이 아닌 1~3,000자다. 빈 글은 저장되지 않는다(`QuestionAnswer.java:108-113`). 그래서 질문 답변 원본에는 재료 부족 409가 생기지 않는다.
- 엽서의 원본 글 한도도 3,000자다(`Postcard.java:16`, `79-80`). 답변 한도와 같아 정상 답변은 이 검사에 걸리지 않는다.
- 답변 조회 결과의 첨부에는 `type`, `available`, `thumbnail`이 있다(`QuestionAnswerResult.java:23-34`). 첨부는 `answerId, sortOrder` 순으로 읽는다(`QuestionAttachmentJpaRepository.java:9-12`).
- 질문 원문은 결과의 `question`이다(`QuestionAnswerResult.java:14`, `36-48`). 저장 위치는 질문을 배정할 때 한 번 저장하는 `question_prompt.question_snapshot`(최대 300자)이다(`QuestionPrompt.java:13`, `34`, `QuestionPromptJpaEntity.java:45-46`). 관리자 수정은 질문 풀만 바꾸고 스냅샷은 그대로다(`UpdateAdminQuestionService.java:29`, [질문 문서](../question/README.md)).
- 질문 답변 읽기 권한은 가족 `canRecord`다(`FamilyQuestionPetAccessAdapter.java:19-40`). 그 아이의 답변만 찾고(`QuestionAnswerPersistenceAdapter.java:23-25`), 없으면 `QuestionAnswerNotFoundException`이 나서(`GetQuestionAnswerService.java:24`) 공통 처리가 404 `NOT_FOUND`로 바꾼다(`GlobalExceptionHandler.java:37-40`). 작성자 확인은 수정·삭제에만 있다(`QuestionAnswer.java:84-92`).
- `GetQuestionAnswerService`는 클래스에 `REQUIRES_NEW` + `REPEATABLE_READ` 읽기 전용 트랜잭션을 건다(`GetQuestionAnswerService.java:12-15`). 엽서 요청 트랜잭션 안에서 불러도 별도 트랜잭션으로 읽는다. 사진을 읽는 `GetQuestionFileService`는 엽서 트랜잭션에 참여한다.
- 질문 답변 삭제는 첨부를 비운 뒤 행을 지우는 hard delete다(`DeleteQuestionAnswerService.java:17-20`). 그래서 요청 때 사진까지 복사해야 한다(일기와 같은 `sources/{엽서ID}.jpg`, `VolumePostcardFileAdapter.java:25-34`).
- postcard `domain`은 다른 도메인을 import할 수 없다(`HexagonalArchitectureTest.java:19-40`, #52-S9). `adapter/out/persistence`는 어떤 `application.port.in`도 import할 수 없다(`HexagonalArchitectureTest.java:53-55`). question `domain`·`application`도 다른 도메인을 import할 수 없다(`QuestionArchitectureTest.java:39-68`, #31-S21). 일기 어댑터는 `adapter/out/diary`에서 diary `port/in`만 부른다(`DiaryPostcardSourceAdapter.java:4-8`, `14`).
- Cloudflare 프롬프트는 지금 원본 글을 "owner's diary" 문구로 넣고(`CloudflarePostcardImageAdapter.java:163`), 1,000자에서 자른다(`CloudflarePostcardImageAdapter.java:45`, `177-182`).
- `postcards` 열은 `ddl-auto: update`가 엔티티로 만든다. 기본값 없는 NOT NULL 열은 행이 있는 테이블에 더해지지 않는다([#103 정한 것](generate.md#정한-것)의 `generator` 열). 레포의 엔티티와 `db/postcard-schema.sql`(`postcard-schema.sql:1-25`)에는 `source_kind` CHECK가 없다. 운영 DB에 CHECK가 따로 있는지는 확인 필요.
