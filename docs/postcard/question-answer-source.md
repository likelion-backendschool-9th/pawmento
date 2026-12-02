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
- Then  202와 `{"status":"PROCESSING"}`을 받는다
- Then  상세가 `source: {"kind":"QUESTION_ANSWER","id":5}`, `text: "공원 벤치 옆 낙엽 더미"`를 돌려준다
- Then  사진 31의 썸네일이 복사된다

#125-S2 실패: 만들 수 없는 요청 [테스트]
- Given 답변 6번이 A의 다른 반려동물 보리의 것이다
- When  A가 `petId=10`, `source: {"kind":"QUESTION_ANSWER","id":6}`으로 요청한다
- Then  404와 `code: "NOT_FOUND"`를 받는다
- Given 콩이의 일기 7번이 있고, 콩이의 답변 7번은 없다
- When  A가 `source: {"kind":"QUESTION_ANSWER","id":7}`로 요청한다
- Then  404를 받는다 (일기 ID와 답변 ID를 섞지 않는다, #115)
- Given 반려동물 20이 회원 B의 것이고 그 아이의 답변 8번이 있다
- When  A가 `petId=20`, 답변 8번으로 요청한다
- Then  403과 `code: "FORBIDDEN"`을 받는다
- Given 콩이의 답변 9번이 글 없이 열 수 없는 사진(`available: false`)만 있다
- When  A가 `note` 없이 답변 9번으로 요청한다
- Then  409와 `message: "그림으로 만들 내용이 부족해요. 다른 기록을 고르거나 설명을 더해 주세요."`를 받는다
- Then  모든 경우에 엽서 행, 사용 횟수, 복사한 사진 파일이 늘지 않는다

## 2. 복사본으로 그리기 (#125-R2)
생성 작업은 원본 답변을 다시 읽지 않고 요청 때 복사한 질문 원문·답변 글·첫 사진으로 그린다.

#125-S3 원본 답변을 지운 뒤 완성 [테스트]
- Given #125-S1의 엽서가 `PROCESSING`이다
- Given 요청 뒤 답변 5번이 삭제됐다
- When  생성 작업이 한 번 돈다
- Then  가짜 생성기가 요청 때의 질문 "오늘 가장 좋아한 장소는?", 답변 글, 사진 31을 받는다
- Then  엽서가 `COMPLETED`가 되고 `source.kind`는 `QUESTION_ANSWER`로 남는다

#125-S4 프롬프트에 질문과 답변 [테스트]
- Given 생성 요청에 질문 "오늘 가장 좋아한 장소는?"과 답변 "공원 벤치 옆 낙엽 더미"가 있다
- When  Cloudflare 어댑터가 프롬프트를 만든다
- Then  프롬프트에 질문과 답변이 모두 들어간다
- Then  질문 답변 엽서의 프롬프트에는 일기 문구("owner's diary")가 들어가지 않는다

## 범위 밖
- 프론트엔드 엽서 HTTP 연결, 기억 뽑기 화면: #129. 프론트에 질문 답변 API 클라이언트가 아직 없어, 우체통에서 질문 답변을 고르는 것은 #129 계획의 질문에서 정한다
- 가족(소유자가 아닌 회원)의 엽서 요청: #103과 같이 소유자만 허용한다
- 산책 원본(`WALK`): #126
- 사진 여러 장, 프로필 사진·추가 업로드: #127
- 질문 도메인의 권한·삭제 규칙 변경: 엽서는 [질문 문서](../question/README.md)의 읽기 규칙을 그대로 쓴다

## 작업 순서
1. 질문 답변 원본 요청과 복사 — #125-S1, #125-S2, #125-S3
   - 파일: `postcard/domain/PostcardSourceKind`, `Postcard`(질문 복사 필드), `PostcardJpaEntity`, `RequestPostcardRequest`(`@Pattern`에 `QUESTION_ANSWER`), `LoadPostcardSourcePort`·`PostcardSource`(질문 필드), `DiaryPostcardSourceAdapter`를 kind별로 고르는 구조로 바꾸고 `QuestionAnswerPostcardSourceAdapter` 추가(question `port/in`의 `GetQuestionAnswerUseCase`·`GetQuestionFileUseCase`만 호출), `PostcardImageRequest`·`ProcessPostcardWorkService`(질문 전달), `PostcardScenarioTest`·`PostcardWorkScenarioTest`, `docs/postcard/generate.md`(#103-S2의 `QUESTION_ANSWER` 400을 고침 표시)
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.*' --tests '*HexagonalArchitectureTest' --tests '*QuestionArchitectureTest'` (Docker가 필요한 시나리오 테스트는 원격에서)
2. Cloudflare 프롬프트에 질문 넣기 — #125-S4
   - 파일: `postcard/adapter/out/ai/CloudflarePostcardImageAdapter`, `CloudflarePostcardImageAdapterTest`
   - 확인: `./gradlew test --tests '*CloudflarePostcardImageAdapterTest'`

## 가정
- 질문 원문은 새 열 `postcards.source_question`(300자 이하, null 가능)에 복사하고, 답변 글은 기존 `source_content`에 둔다. 일기 엽서는 `null`이다. 한 열에 이어 붙이면 답변 3,000자 한도가 줄고 상세 `text`에 질문이 섞인다.
- 답변 글, 열 수 있는 사진, `note`가 모두 없으면 일기와 같은 409다. 질문 원문만으로는 만들지 않는다. 질문은 모든 아이에게 같은 문장이라 그 아이의 기억이 아니다.
- 다른 반려동물의 답변은 404, 남의 반려동물은 403이다. 이슈 본문의 "남의 답변이면 403·404"는 이 두 경우로 읽는다.
- 같은 아이의 다른 가족이 쓴 답변도 소유자가 엽서로 만들 수 있다. 일기와 같다.
- 상세 `text`는 답변 글 앞 200자다. 답변 글이 없으면 `note`, 둘 다 없으면 `""`다. 일기 엽서의 규칙([#103 데이터 구조](generate.md#데이터-구조)의 `title`, `text`)을 그대로 따른다. 질문 원문은 `text`에 넣지 않는다.
- 첫 사진은 일기와 같은 조건(`IMAGE`, `available`, 썸네일 있음)으로 첨부 순서에서 처음 맞는 것이다. 질문 답변 조회 결과의 첨부에 이 세 값이 모두 있는지는 확인 필요.

## 참고
- 엽서 요청은 반려동물 소유를 먼저 확인한 뒤 원본을 읽는다(`RequestPostcardService.java:29-32`). 원본 종류 enum은 `DIARY` 하나이고(`PostcardSourceKind.java:3-6`), 웹 검증 `@Pattern(regexp = "DIARY")`가 다른 kind를 400으로 막는다(`RequestPostcardRequest.java:13-18`). 서비스는 kind로 어댑터를 고르지 않고 `LoadPostcardSourcePort` 하나를 부르며(`RequestPostcardService.java:27-58`), 구현은 `DiaryPostcardSourceAdapter`뿐이다(`DiaryPostcardSourceAdapter.java:4-18`).
- 원본 내용을 담는 `PostcardSource`는 글과 첫 사진 ID만 담는다(`PostcardSource.java:4`, 지휘 확인).
- 생성 작업은 원본을 다시 읽지 않고 복사한 `sourceContent`·`sourceNote`·종·품종·복사 사진으로 생성기 요청을 만든다(`ProcessPostcardWorkService.java:71-75`).
- question은 다른 도메인이 부를 입력 포트로 `GetQuestionAnswerUseCase`(`GetQuestionAnswerUseCase.java:3-4`, 쿼리 `memberId, petId, answerId`)와 `GetQuestionFileUseCase`(`GetQuestionFileQuery.java:3-4`, `thumbnail` 포함)를 제공한다.
- 질문 원문은 결과의 `question`이다(`QuestionAnswerResult.java:14`, `36-48`). 저장 위치는 `question_prompt.question_snapshot`(최대 300자, `QuestionPromptJpaEntity.java:45-46`)이다. 관리자가 질문을 고친 뒤에도 이 값이 그대로인지는 확인 필요.
- 답변 글은 최대 3,000자다(`QuestionAnswerJpaEntity.java:42-43`). 엽서의 글 길이 검사(`Postcard.java:79-80`, 지휘 확인)가 같은 한도인지는 확인 필요.
- 첨부는 `answerId, sortOrder` 순으로 읽는다(`QuestionAttachmentJpaRepository.java:9-12`).
- 질문 답변 읽기 권한은 가족 `canRecord`이고(`FamilyQuestionPetAccessAdapter.java:19-40`), 그 아이의 답변이 아니면 404다(`QuestionAnswerPersistenceAdapter.java:23-25`). 작성자 확인은 수정·삭제에만 있다(`QuestionAnswer.java:84-92`).
- `GetQuestionAnswerService.get`은 `REQUIRES_NEW` + `REPEATABLE_READ`로 돈다(`GetQuestionAnswerService.java:16-25`). 엽서 요청 트랜잭션 안에서 불러도 별도 트랜잭션으로 읽는다.
- 질문 답변 삭제는 첨부를 비운 뒤 행을 지우는 hard delete다(`DeleteQuestionAnswerService.java:17-20`). 그래서 요청 때 사진까지 복사해야 한다(일기와 같은 `sources/{엽서ID}.jpg`, `VolumePostcardFileAdapter.java:25-34`).
- postcard `domain`은 다른 도메인을 import할 수 없다(`HexagonalArchitectureTest.java:19-40`, #52-S9). question `domain`·`application`도 다른 도메인을 import할 수 없다(`QuestionArchitectureTest.java:39-68`, #31-S21). 엽서 출력 어댑터가 question `port/in`만 부르면 두 규칙에 걸리지 않는다. 일기 어댑터가 같은 방식이다(`DiaryPostcardSourceAdapter.java:4-8`).
- Cloudflare 프롬프트는 지금 원본 글을 "owner's diary" 문구로 넣는다(`CloudflarePostcardImageAdapter.java:163`, 지휘 확인).
- `postcards` 열은 `ddl-auto: update`가 엔티티로 만든다. 레포의 엔티티와 `db/postcard-schema.sql`(`postcard-schema.sql:1-25`)에는 `source_kind` CHECK가 없다. 운영 DB에 CHECK가 따로 있는지는 확인 필요.
