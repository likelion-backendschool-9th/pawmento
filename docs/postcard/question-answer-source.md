# 엽서 원본에 질문 답변 추가

관련 이슈: [#125](https://github.com/likelion-backendschool-9th/pawmento/issues/125) · 기반 계획: [정원 우체통 AI 엽서 생성](generate.md)(#103)

## 한눈에
- 끝나면: 정원 모드 반려동물의 소유자가 본인이 쓴 질문 답변 하나를 골라 `source: {"kind":"QUESTION_ANSWER","id":…}`로 엽서를 요청한다. 서버는 요청 때 질문 원문, 답변 글, 첫 사진을 복사해 일기와 같은 방식으로 그린다. 원본 답변을 지워도 엽서는 완성되고, 상세의 `source.kind`는 `QUESTION_ANSWER`다.
- 이번 범위: 서버 API까지. 프론트엔드 엽서 HTTP 연결은 [#129](https://github.com/likelion-backendschool-9th/pawmento/issues/129)에서 한다.
- 결정 필요: 없음. 리뷰와 12/3 정책 정정으로 정한 것은 [정한 것](#정한-것)에 적었다
- 규모: 3단계

## 1. 질문 답변으로 요청 (#125-R1)
소유자가 본인이 쓴 질문 답변을 원본으로 고르면, 요청 시점의 질문 원문·답변 글·첫 사진을 복사한 엽서가 `PROCESSING`으로 저장되고 상세의 `source`가 `{"kind":"QUESTION_ANSWER","id":<답변 ID>}`다.

#125-S1 정상 [테스트]
- Given 회원 A의 반려동물 콩이(petId 10)가 `GARDEN` 모드다
- Given 콩이의 질문 "오늘 가장 좋아한 장소는?"에 A가 쓴 답변 5번이 있고, 글 "공원 벤치 옆 낙엽 더미"와 사진 두 장(첨부 순서 31, 32)이 있다
- When  A가 `POST /api/v1/postcards?petId=10`에 `{"source":{"kind":"QUESTION_ANSWER","id":5},"thirdPartyConsent":true,"overseasTransferConsent":true,"adultConfirmed":true,"consentVersion":1}`을 보낸다. (고침 #797: 만 18세 이상 확인 추가) (고침 #892: 제3자 제공·국외 이전 동의와 동의 버전 추가)
- Then  202와 `{"postcardId": 1, "status": "PROCESSING"}`을 받는다
- Then  `GET /api/v1/postcards/1?petId=10`이 `source: {"kind":"QUESTION_ANSWER","id":5}`를 돌려준다
- Then  같은 상세의 `text`가 `"공원 벤치 옆 낙엽 더미"`다
- Then  사진 31의 썸네일이 복사된다

#125-S2 실패: 그 아이의 답변이 아니거나 본인이 쓰지 않음 [테스트]
- Given 답변 6번이 A의 다른 반려동물 보리의 것이다
- When  A가 `petId=10`, `source: {"kind":"QUESTION_ANSWER","id":6}`으로 요청한다
- Then  404와 `code: "NOT_FOUND"`를 받는다
- Given 콩이의 일기 7번이 있고, 콩이의 답변 7번은 없다
- When  A가 `source: {"kind":"QUESTION_ANSWER","id":7}`로 요청한다
- Then  404를 받는다 (일기 ID와 답변 ID를 섞지 않는다, #115)
- Given 콩이의 답변 8번을 가족 C가 썼다
- When  A가 `source: {"kind":"QUESTION_ANSWER","id":8}`로 요청한다
- Then  404를 받는다 (다른 가족이 쓴 기록은 재료로 쓰지 않는다)
- Then  세 경우 모두 엽서 행, 사용 횟수, 복사한 사진 파일이 늘지 않는다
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
- When  Gemini 어댑터가 프롬프트를 만든다. (고침 #797: Gemini 어댑터로 검증)
- Then  프롬프트에 질문 전체와 답변 앞 1,000자가 따로 들어간다
- Then  질문 답변 엽서의 프롬프트에는 일기 문구("owner's diary")가 들어가지 않는다

#125-S5 기존 일기 엽서 [테스트]
- Given `source_question` 열이 없던 스키마에 일기 엽서 1이 `COMPLETED`로 저장돼 있다
- When  새 엔티티로 서버가 떠서 열이 더해진다
- Then  엽서 1의 `source_question`은 `null`이다
- Then  `GET /api/v1/postcards/1?petId=10`과 목록이 열을 더하기 전과 같은 값을 돌려준다
- Given 기존 서버처럼 `postcards`에 `CHECK (source_kind = 'DIARY')`가 있고 일기 엽서 1이 저장돼 있다
- When  `db/postcard-schema.sql`을 두 번 실행한다
- Then  두 번 모두 오류가 없고 엽서 1이 그대로 남는다
- Then  `source_kind`가 `QUESTION_ANSWER`인 행이 저장된다

#125-S6 연결 하나로 요청 [테스트]
- Given 테스트 DB 연결 풀의 최대 크기가 2이고, 요청하는 동안 다른 연결 하나를 잡아 둔다 (풀을 1로 두면 준비 단계의 회원 가입이 먼저 대기 시간 초과로 실패한다)
- When  A가 사진이 있는 본인 답변으로 엽서를 요청한다
- Then  연결 대기 시간 초과 없이 202를 받는다 (요청 하나가 DB 연결을 동시에 두 개 쓰지 않는다)

#125-S7 원본을 읽는 사이 소유자가 바뀜 [테스트]
- Given 회원 A의 콩이에 A가 쓴 사진 있는 답변 5번이 있다
- Given A가 엽서를 요청하고, 서버가 원본 사진을 읽는 사이 콩이의 소유자가 회원 B로 바뀐다
- When  쓰기 트랜잭션이 소유를 다시 확인한다
- Then  403을 받는다
- Then  엽서 행과 A의 사용 횟수가 늘지 않는다
- 요청 동안 열린 JPA 세션(OSIV)의 1차 캐시가 아니라 DB에서 소유를 다시 읽어야 이 결과가 나온다 (PR #547 리뷰 반영)

## 범위 밖
- 프론트엔드 엽서 HTTP 연결, 기억 뽑기 화면: #129. #129 3단계가 본인이 쓴 일기와 질문 답변을 함께 무작위로 뽑는다. 질문 답변은 `GET /questions/answers?authorMemberId=`를 쓴다. #129 3단계는 이 계획의 작업 순서 1이 develop에 머지된 뒤 머지한다
- 일기 원본의 작성자 확인과 일기 목록의 `authorMemberId` 거르기: #526을 다시 열어서 한다
- 가족(소유자가 아닌 회원)의 엽서 요청: #103과 같이 소유자만 허용한다
- 산책 원본(`WALK`): #126
- 사진 여러 장, 프로필 사진·추가 업로드: #127
- 질문 도메인의 권한·삭제 규칙 변경: 엽서는 [질문 문서](../question/README.md)의 읽기 규칙을 그대로 쓴다

## 작업 순서
1. 질문 답변 원본 요청과 복사 — #125-S1, #125-S2, #125-S3, #125-S5, #125-S6, #125-S7
   - 파일: `postcard/domain/PostcardSourceKind`, `Postcard`(질문 복사 필드), `PostcardJpaEntity`, `RequestPostcardRequest`(`@Pattern`에 `QUESTION_ANSWER`), `LoadPostcardSourcePort`·`PostcardSource`(질문 필드), `DiaryPostcardSourceAdapter`를 kind별로 고르는 구조로 바꾸고 새 `postcard/adapter/out/question/QuestionAnswerPostcardSourceAdapter` 추가(question `port/in`의 `GetQuestionAnswerUseCase`·`GetQuestionFileUseCase`만 호출하고, 답변의 `author.memberId`가 요청한 회원이 아니면 404. `adapter/out/persistence` 아래에는 두지 않는다), `RequestPostcardService`(원본 먼저 읽고 짧은 쓰기 트랜잭션으로 저장), `PostcardImageRequest`·`ProcessPostcardWorkService`(질문 전달), `PostcardScenarioTest`·`PostcardWorkScenarioTest`·`PostcardSchemaUpgradeTest`
   - 파일: `db/postcard-schema.sql`. Hibernate가 만든 `postcards_source_kind_check`를 지우고 `ck_postcards_source_kind_v2`(`DIARY`, `QUESTION_ANSWER`)를 한 번만 더한다. `db/media-schema.sql`의 `ck_media_assets_purpose_v2`와 같은 방식이다
   - 파일: `Postcard`의 길이 오류 문구 "일기 글이 너무 길어요."를 원본 공통 문구 "기록 글이 너무 길어요."로 바꾼다
   - 파일: `docs/postcard/generate.md`. 아래 문장마다 `(고침 #125: 질문 답변 원본 추가)`를 붙인다
     - #103-R1 설명: "원본(이번에는 일기)"과 복사하는 재료에 질문 답변을 더한다
     - #103-S2 When: 400 목록에서 `QUESTION_ANSWER`를 빼고 `WALK`는 남긴다
     - API 절의 `source` 설명: `DIARY`와 `QUESTION_ANSWER`를 받는다. `id`는 kind에 따라 `diaryId` 또는 답변 ID다
     - 데이터 구조: `source_kind` 설명의 "후속 `QUESTION_ANSWER`"를 받는 값으로 바꾼다. `source_content`는 일기 글 또는 답변 글이다. `source_question` 행을 더한다. `text`는 원본 글 앞 200자다
     - 정한 것의 생성기 포트 재료: 질문 원문을 더한다
     - 정한 것의 외부 전송 정보: 질문 원문과 답변 글을 더한다. #129 동의 안내의 근거다
     - 정한 것의 원본 종류: "이번에는 `DIARY`만 받는다"를 `DIARY`와 `QUESTION_ANSWER`를 받는다로 바꾼다
     - 정한 것의 요청 때 복사하는 재료: 질문 원문과 답변 글을 더한다
     - 범위 밖의 질문 답변 원본 항목을 지운다
   - 파일: `docs/legal/service-terms.md` 근거의 AI 기능 항목. "일기 글"만 적은 근거에 질문 원문과 답변 글을 더한다. 약관 본문은 "기록의 사진과 글"이라 바꾸지 않는다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.PostcardScenarioTest' --tests 'com.pawmento.postcard.PostcardWorkScenarioTest' --tests '*PostcardSchemaUpgradeTest'` (원격 Docker), `./gradlew test --tests '*HexagonalArchitectureTest' --tests '*QuestionArchitectureTest'` (로컬)
2. Gemini 프롬프트에 질문 넣기 — #125-S4
   - 파일: `postcard/adapter/out/ai/GeminiPostcardImageAdapter`, `GeminiPostcardImageAdapterTest`
   - 확인: `./gradlew test --tests '*GeminiPostcardImageAdapterTest'`
3. 엽서 그림 재료에서 품종 빼기 — [#512](https://github.com/likelion-backendschool-9th/pawmento/issues/512)의 시나리오 1~4
   - 파일: `RequestPostcardService`, `PostcardPet`, `Postcard`(`sourcePetBreed`), `PostcardImageRequest`, `ProcessPostcardWorkService`, `CloudflarePostcardImageAdapter`, `FakePostcardImageAdapter`와 각 테스트, `docs/postcard/generate.md`(#103-S4·S15, 데이터 구조, 정한 것의 생성기 재료·동의·아이 모습 문장)
   - 파일: `PetPostcardAdapter`(pet에서 품종을 읽지 않는다), `PostcardJpaEntity`(`sourcePetBreed` 필드), `docs/legal/service-terms.md`의 외부 AI 서비스 조항 본문과 근거의 AI 기능 항목("종류·품종"·"종·품종"을 종만으로), `docs/legal/privacy-consent.md`의 AI 기능 수집 항목과 Cloudflare 제공 항목(PR #566 리뷰 반영)
   - `postcards.source_pet_breed` 열은 이번에 지우지 않는다. 코드에서 읽고 쓰는 곳만 없애고, 새 엽서에는 `null`로 남는다. `ddl-auto: update`는 열을 지우지 않으므로 [#516](../pet/species-selection.md)의 `pets.breed` 삭제 때 함께 지운다. (2026-12-03 담당자 결정)
   - 시나리오. 테스트 이름은 이 번호로 시작한다. 바뀐 #103 시나리오는 번호를 그대로 두고 `(고침 #512: 엽서 재료에서 품종 제외)`를 붙인다
     - #512-S1 [테스트] Given 콩이는 종 `DOG`, 품종 `말티즈`가 서버에 남아 있다. When 엽서를 요청하고 생성 작업이 돈다. Then 생성기는 종 `DOG`만 받는다. Gemini 프롬프트에서 품종을 제외하는 것은 #512-S2가 확인한다. (고침 #797: Gemini 프롬프트 검증 연결)
     - #512-S2 [테스트] Given 사진이 없는 원본이다. When Gemini 어댑터가 프롬프트를 만든다. Then 아이 모습을 종으로만 적는다(`cat`, `(breed: …)` 없음). (고침 #797: Gemini 어댑터로 검증)
     - #512-S3 [테스트] Given 이 변경 전에 요청돼 `source_pet_breed`에 `말티즈`가 저장된 만드는 중 엽서가 있다. When 생성 작업이 돈다. Then 품종 없이 그려 `COMPLETED`가 되고, 목록·상세 응답 필드는 이전과 같다
     - #512-S4 [직접] Given `docs/postcard/generate.md`, `docs/legal/service-terms.md`의 본문·근거, `docs/legal/privacy-consent.md`의 AI 수집·제공 항목. When 품종을 보낸다는 문장을 찾는다. Then 생성기 재료·외부 전송·동의·아이 모습·복사 재료 문장이 종만 적고, 바뀐 문장마다 `(고침 #512: 엽서 재료에서 품종 제외)`가 있다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.PostcardWorkScenarioTest' --tests '*GeminiPostcardImageAdapterTest'` (원격 Docker)

## 정한 것
- 엽서는 본인이 쓴 일기와 질문 답변으로만 만든다. 다른 가족이 쓴 기록은 개인정보라 재료로 쓰지 않는다. (2026-12-03 담당자 결정. 앞서 나온 가족 기록 허용안은 취소)
- 탈퇴한 회원이 만든 엽서는 지운다. 본인 기록만 쓰므로 탈퇴 회원의 글은 그 회원의 엽서에만 복사된다. 지우는 코드는 탈퇴 작업(#518·#511)에서 만든다. (2026-12-03 담당자 결정)
- 원본은 엽서 쓰기 트랜잭션 밖에서 먼저 읽는다. 소유 확인, 원본 글, 첫 사진 썸네일 바이트를 읽은 뒤 짧은 쓰기 트랜잭션에서 소유를 다시 확인하고 횟수 차감과 저장, 사진 저장을 한다. 질문 답변 조회는 `REQUIRES_NEW`라 엽서 트랜잭션 안에서 부르면 연결을 쥔 채 하나를 더 잡는다. 풀 크기 설정이 없어 Hikari 기본값(최대 10개, 대기 30초)이고, 동시 요청이 풀 크기에 닿으면 서로 기다리다 모두 실패한다. 베타의 하루 제한은 정식 운영에서 풀리므로 제한에 기대지 않는다. `REQUIRES_NEW`는 답변 버전과 첨부가 섞이지 않게 #148에서 둔 것이라 그대로 둔다([질문 흐름](../question/question-flow.md)). 읽은 뒤 저장 전에 원본이 지워져도 읽어 둔 복사본으로 만든다. #125-S3과 같은 결과다. 일기 원본도 같은 순서로 읽는다. (PR #521 리뷰 반영, 2026-12-03 담당자 결정)

## 가정
- 질문 원문은 새 열 `postcards.source_question`(300자 이하, null 가능)에 복사하고, 답변 글은 기존 `source_content`에 둔다. 일기 엽서는 `null`이다. 한 열에 이어 붙이면 상세 `text`에 질문이 섞이고 프롬프트에서 답변이 잘린다.
- 다른 반려동물의 답변은 404, 남의 반려동물은 403이다. 이슈 본문의 "다른 반려동물의 답변이나 남의 답변이면 일기와 같은 403·404"는 이 두 경우로 읽는다.
- 다른 가족이 쓴 답변으로 요청하면 그 아이의 답변이 아닐 때와 같은 404다. 질문 쪽은 작성자를 수정·삭제에서만 확인하므로(`QuestionAnswer.java:84-92`) 엽서 어댑터가 `author.memberId`를 따로 확인한다.
- 상세 `text`는 답변 글 앞 200자다. 질문 원문은 `text`에 넣지 않는다. 제목은 [#103 가정](generate.md#가정)의 고정 문구다.
- 프롬프트는 질문과 답변을 따로 넣는다. 질문은 최대 300자라 자르지 않고, 답변은 일기 글과 같이 앞 1,000자로 자른다.
- 사진이 없으면 아이 모습은 반려동물 종류로만 맞춘다. 저장된 품종이 있어도 보내지 않는다. (고침 #512: 엽서 재료에서 품종 제외) (고침 #797: 반려동물 종류로 표기 통일)
- 첫 사진은 일기와 같은 조건으로 고른다. 첨부 순서에서 `type`이 `IMAGE`이고 `available`이며 `thumbnail`이 있는 첫 장이다.

## 참고
- 엽서 요청은 반려동물 소유를 먼저 확인한 뒤 원본을 읽는다(`RequestPostcardService.java:29-32`). 원본 종류 enum은 `DIARY` 하나이고(`PostcardSourceKind.java:3-6`), 웹 검증 `@Pattern(regexp = "DIARY")`가 다른 kind를 400으로 막는다(`RequestPostcardRequest.java:13-18`). 서비스는 kind로 어댑터를 고르지 않고 `LoadPostcardSourcePort` 하나를 부르며(`RequestPostcardService.java:27-58`), 구현은 `DiaryPostcardSourceAdapter`뿐이다(`DiaryPostcardSourceAdapter.java:4-18`).
- 원본 내용을 담는 `PostcardSource`는 글과 첫 사진 ID만 담는다(`PostcardSource.java:4`).
- 생성 작업은 원본을 다시 읽지 않고 복사한 `sourceContent`·`sourceNote`·종·복사 사진으로 생성기 요청을 만든다(`ProcessPostcardWorkService.java:71-75`). 품종 값도 함께 넘긴다. 등록 화면은 종만 입력받지만 저장된 품종이 있으면 보내진다(`frontend/features/pet/components/PetIntroductionFields.tsx:53`).
- question은 다른 도메인이 부를 입력 포트로 `GetQuestionAnswerUseCase`(`GetQuestionAnswerUseCase.java:3-4`, 쿼리 `memberId, petId, answerId`는 `GetQuestionAnswerQuery.java:3`)와 `GetQuestionFileUseCase`(`GetQuestionFileQuery.java:3-4`, `thumbnail` 포함)를 제공한다.
- 답변 글은 공백이 아닌 1~3,000자다. 빈 글은 저장되지 않는다(`QuestionAnswer.java:108-113`). 그래서 질문 답변 원본에는 재료 부족 409가 생기지 않는다.
- 엽서의 원본 글 한도도 3,000자다(`Postcard.java:16`, `79-80`). 답변 한도와 같아 정상 답변은 이 검사에 걸리지 않는다.
- 답변 조회 결과의 첨부에는 `type`, `available`, `thumbnail`이 있다(`QuestionAnswerResult.java:23-34`). 첨부는 `answerId, sortOrder` 순으로 읽는다(`QuestionAttachmentJpaRepository.java:9-12`).
- 질문 원문은 결과의 `question`이다(`QuestionAnswerResult.java:14`, `36-48`). 저장 위치는 질문을 배정할 때 한 번 저장하는 `question_prompt.question_snapshot`(최대 300자)이다(`QuestionPrompt.java:13`, `34`, `QuestionPromptJpaEntity.java:45-46`). 관리자 수정은 질문 풀만 바꾸고 스냅샷은 그대로다(`UpdateAdminQuestionService.java:29`, [질문 문서](../question/README.md)).
- 질문 답변 읽기 권한은 가족 `canRecord`다(`FamilyQuestionPetAccessAdapter.java:19-40`). 그 아이의 답변만 찾고(`QuestionAnswerPersistenceAdapter.java:23-25`), 없으면 `QuestionAnswerNotFoundException`이 나서(`GetQuestionAnswerService.java:24`) 공통 처리가 404 `NOT_FOUND`로 바꾼다(`GlobalExceptionHandler.java:37-40`). 작성자 확인은 수정·삭제에만 있다(`QuestionAnswer.java:84-92`).
- `GetQuestionAnswerService`는 클래스에 `REQUIRES_NEW` + `REPEATABLE_READ` 읽기 전용 트랜잭션을 건다(`GetQuestionAnswerService.java:12-15`). 엽서 요청 트랜잭션 안에서 불러도 별도 트랜잭션으로 읽는다. 사진을 읽는 `GetQuestionFileService`는 엽서 트랜잭션에 참여한다.
- 질문 답변 삭제는 첨부를 비운 뒤 행을 지우는 hard delete다(`DeleteQuestionAnswerService.java:17-20`). 그래서 요청 때 사진까지 복사해야 한다(일기와 같은 `sources/{엽서ID}.jpg`, `VolumePostcardFileAdapter.java:25-34`).
- postcard `domain`은 다른 도메인을 import할 수 없다(`HexagonalArchitectureTest.java:19-40`, #52-S9). `adapter/out/persistence`는 어떤 `application.port.in`도 import할 수 없다(`HexagonalArchitectureTest.java:53-55`). question `domain`·`application`도 다른 도메인을 import할 수 없다(`QuestionArchitectureTest.java:39-68`, #31-S21). 일기 어댑터는 `adapter/out/diary`에서 diary `port/in`만 부른다(`DiaryPostcardSourceAdapter.java:4-8`, `14`).
- `GeminiPostcardImageAdapter`는 일기 원본의 글을 "owner's diary" 문구에 넣는다. `clip`은 이 글을 최대 1,000자로 줄인다. (고침 #797: Gemini 어댑터로 교체)
- `postcards` 열은 `ddl-auto: update`가 엔티티로 만든다. 기본값 없는 NOT NULL 열은 행이 있는 테이블에 더해지지 않는다([#103 정한 것](generate.md#정한-것)의 `generator` 열). Hibernate는 `@Enumerated(STRING)` 열에 CHECK를 만들어, develop으로 만든 DB에는 `postcards_source_kind_check CHECK (source_kind = 'DIARY')`가 있다. enum에 값을 더하고 `ddl-auto: update`를 돌려도 이 제약은 바뀌지 않아 `QUESTION_ANSWER` 저장이 실패한다(PR #521 리뷰에서 Testcontainers로 재현). 새 테이블은 두 값을 모두 허용하므로 빈 DB로 도는 테스트로는 잡히지 않는다.
