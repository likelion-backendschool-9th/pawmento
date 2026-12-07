# 엽서 그림 생성기를 Gemini로 바꾸기

관련 이슈: [#797](https://github.com/likelion-backendschool-9th/pawmento/issues/797). 기존 계획: [엽서 생성](generate.md)

## 한눈에
- 끝나면: 설정 `pawmento.postcard.generator=gemini`로 두면 엽서 그림을 유료 등급 Gemini 이미지 모델 `gemini-nano-banana-2.1`이 그린다. 그림 생성 쪽 서비스 코드는 바뀌지 않고 `GeneratePostcardImagePort` 뒤의 어댑터와 설정만 바뀐다. Cloudflare 어댑터는 지운다. 팀 전체 하루 상한은 20장에서 100장으로 돌아가고, 약관·동의 문구의 외부 AI 서비스는 Google(Gemini API)로 바뀐다. 개인정보 처리방침에 국외 이전 항목이 생긴다. Gemini 약관에 맞춰 엽서 요청은 "만 18세 이상" 확인을 받아야 만들어진다.
- 결정 필요: 없음
- 선행 조건: 배포 뒤 실제 확인(#797-S11) 전에 담당자가 엽서 전용 Google 계정과 Cloud 프로젝트를 만들고, 결제 계정을 연결한 뒤 Gemini API 키를 발급한다. 결제 계정이 연결된 프로젝트의 키여야 유료 등급이다. 같은 때 그 결제 계정에 월 $70 예산 알림을 만든다.
- 규모: 5단계

## 1. Gemini 어댑터 (#797-R1)
설정 `pawmento.postcard.generator`가 `gemini`이면 Gemini 어댑터가 포트를 맡아, 엽서 재료로 Interactions API를 한 번 불러 1K 가로(요청 비율 3:2) 그림을 받는다. 엽서에는 생성기 이름 `gemini`가 저장된다.

#797-S1 정상 [테스트]
- Given 설정이 `gemini.api-key: test-key`, `gemini.model: gemini-nano-banana-2.1`이다
- Given 가짜 Gemini 서버가 끝까지 온전한 JPEG 한 장을 `steps[].content[]`의 `{"type":"image","mime_type":"image/jpeg","data":<base64>}`로 돌려준다
- When  어댑터가 일기 글 "바닷가에서 노을을 보며 산책했다", 종 `DOG`, 사진 JPEG 한 장으로 그림을 요청한다
- Then  `POST https://generativelanguage.googleapis.com/v1beta/interactions` 한 번이 `x-goog-api-key: test-key`, `Api-Revision: 2026-05-20` 헤더로 나간다
- Then  본문에 `model: gemini-nano-banana-2.1`, 글 입력 하나, `image/jpeg` 사진 입력 하나, `response_format`의 `aspect_ratio: 3:2`·`image_size: 1K`, `store: false`가 있다
- Then  어댑터가 받은 JPEG 바이트와 `image/jpeg`를 돌려준다
- When  사진 없이 같은 글로 요청한다
- Then  본문의 입력은 글 하나뿐이다

#797-S2 생성기 선택과 저장 [테스트]
- Given 설정이 `generator: gemini`, `gemini.api-key: test-key`다
- When  애플리케이션이 뜬다
- Then  등록된 `GeneratePostcardImagePort`가 하나이고 `name()`이 `gemini`다
- When  회원 A가 일기로 엽서를 요청한다
- Then  저장된 엽서 행의 `generator` 열이 `gemini`다
- When  `generator: gemini`인데 `api-key`가 비어 있다
- Then  애플리케이션이 시작하지 못한다

## 2. 참고 사진 (#797-R2)
사진이 있는 원본은 그 사진을 참고로 보내 사진 속 아이와 닮게 그린다. 참고 사진 여러 장을 보낼 수 있는지 확인한 결과를 #127에 넘긴다. 포트는 이번에도 사진 한 장만 받는다.

- 정상 경로는 #797-S1(사진 입력 하나)과 #797-S11(실제 그림)이 확인한다.

## 3. 실패와 생성기 전환 (#797-R3)
외부 호출이 실패하거나 받은 그림이 깨졌으면 지금처럼 엽서가 `FAILED`가 되고 회원당 횟수가 돌아온다. 재시작 뒤 이미 호출을 시작한 엽서는 다시 부르지 않는다. 전환 전 생성기로 접수한 엽서는 Gemini로 보내지 않는다.

#797-S3 실패 응답 [테스트]
- Given 가짜 Gemini 서버가 차례로 HTTP 429, HTTP 500, 그림 블록이 없는 200(안전 차단), base64가 깨진 200, 알 수 없는 바이트를 담은 200, 정상 base64에 담긴 잘린 JPEG(끝 표시 `FFD9` 없음)를 돌려준다
- When  어댑터가 각각 그림을 요청한다
- Then  여섯 다 `PostcardGenerationFailedException`이다
- Then  예외 메시지와 로그에 `test-key`와 외부 응답 본문이 없다
- 엽서가 `FAILED`가 되고 회원당 횟수가 돌아오는 것은 [테스트: #103-S5], 재시작 뒤 다시 부르지 않는 것은 [테스트: #103-S13]이 생성기와 상관없이 확인한다

#797-S4 전환 전 생성기로 접수한 엽서 [테스트]
- Given 생성기가 `gemini`이고, `generator`가 `cloudflare`인 `PROCESSING` 엽서 하나가 있다. 회원은 오늘 1장을 썼다
- When  생성 작업이 그 엽서를 선점한다
- Then  가짜 Gemini 서버에 요청이 가지 않는다
- Then  엽서가 `FAILED`가 되고 회원의 오늘 사용 횟수가 0으로 돌아온다

## 4. 하루 상한과 예산 (#797-R4)
팀 전체 하루 상한을 무료 한도 기준 20장에서 베타 기준 100장으로 되돌린다.

#797-S5 운영 설정 [명령]
- Given `.env.prod.example`에 Gemini 설정이 들어 있고 `PAWMENTO_POSTCARD_DAILY_LIMIT_TOTAL`은 없다
- When  `GEMINI_API_KEY=test-key JWT_SECRET=x POSTGRES_PASSWORD=x IMAGE_TAG=x TEAM_PORT=8080 docker compose --env-file .env.prod.example -f compose.yaml -f compose.prod.yaml config`를 실행한다. 예시 파일에서 비어 있는 필수 변수는 가짜 값으로 채운다 (고침 #823: 필수 변수 가짜 값)
- Then  백엔드의 `PAWMENTO_POSTCARD_DAILY_LIMIT_TOTAL`이 `100`이고 `GEMINI_API_KEY`가 `test-key`다
- Then  `CLOUDFLARE_ACCOUNT_ID`, `CLOUDFLARE_AI_TOKEN`, `PAWMENTO_POSTCARD_CLOUDFLARE_MODEL`이 없다

## 5. 외부 AI 서비스 표기 (#797-R5)
요청 동의 문구, 이용약관 제9조의2, 개인정보 수신처 표가 외부 AI 서비스를 Google(Gemini API)로 적고, 유료 등급의 학습·보관 정책을 사실대로 적는다. 개인정보 처리방침은 Google로 보내는 것을 국외 이전으로 공개한다.

#797-S6 문구 [테스트: `frontend/tests/postcard-api.test.ts` #129-S4]
- #129-S4의 동의 문구를 "다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류가 외부 AI 서비스(Google Gemini API)로 보내져요."로 고친다. 새 테스트는 만들지 않는다 (고침 #797: pet 화면과 같은 반려동물 종류로 통일)

#797-S7 약관과 수신처 표 [명령]
- When  `git grep -n -i -E "cloudflare|workers ai" -- frontend/features docs/legal`을 실행한다
- Then  웹 요청 로그 같은 엽서와 무관한 줄과 고친 이력 표기 말고는 나오지 않는다
- When  `git grep -n -E "Gemini|55일" -- docs/legal frontend/features/legal`을 실행한다
- Then  이용약관 초안과 공개본(`service-terms.md`, `serviceTerms.ts`)의 제9조의2 ①이 Google(Gemini API)과 "추가 설명"을 적는다
- Then  같은 조 ③이 "학습에 쓰지 않는", "오용 감시를 위해 보낸 내용과 결과를 55일 동안 기록 보관", "정책 집행용 모델", "권한을 받은 Google 직원"을 적는다 (고침 #822: 정책 집행용 모델 예외와 직원 열람 고지)
- Then  수신처 표(`privacy-consent.md`, `privacyConsent.ts`)의 Gemini 줄이 "AI 엽서 그림 만들기. 학습에 쓰지 않음(오용 감시 기록은 정책 집행용 모델에만 쓰일 수 있음). 오용 감시를 위해 55일 동안 기록 보관하고, 오용이 의심되면 권한을 받은 Google 직원이 볼 수 있음(제공사 정책)"을 적는다 (고침 #822: 정책 집행용 모델 예외와 직원 열람 고지)

#797-S8 국외 이전 공개 [명령]
- When  `git grep -n -E "제28조의8|Google LLC|미국|55일|거부" -- frontend/features/legal/privacyPolicy.ts docs/legal/privacy-consent.md`를 실행한다
- Then  두 파일의 국외 이전 항목에 다음이 하나씩 있다: 이전 근거(개인정보 보호법 제28조의8 제1항 제3호 가목), 이전받는 자(Google LLC와 연락처), 보내는 정보(다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류), 나라(Google 시설이 있는 나라, 미국 등), 시기와 방법(엽서를 요청할 때 네트워크로 전송), 목적(엽서 그림 생성), 보유 기간(오용 감시를 위해 55일), 거부 방법과 효과(엽서를 요청하지 않으면 보내지 않고, 엽서를 만들 수 없음) (고침 #797: pet 화면과 같은 반려동물 종류로 통일)

## 6. 만 18세 이상 확인 (#797-R6)
엽서 생성 요청은 외부 전송 동의와 함께 "만 18세 이상입니다" 확인(`adultConfirmed: true`)을 받아야 만들어진다. 확인이 없으면 횟수를 쓰지 않고 외부로 아무것도 보내지 않는다.

#797-S9 연령 확인 없는 요청 [테스트]
- Given 회원 A의 콩이(petId 10)가 `GARDEN` 모드이고, 일기 7번은 A가 쓴 콩이의 일기로 열 수 있는 사진이 한 장 있다
- When  A가 `POST /api/v1/postcards?petId=10`에 `{"source":{"kind":"DIARY","id":7},"consent":true}`를 보낸다. 또는 `adultConfirmed: false`를 더해 보낸다
- Then  400과 `code: "VALIDATION"`을 받는다
- When  `{"consent":false,"adultConfirmed":true}`로 보낸다(두 boolean의 순서가 뒤바뀐 실수를 잡는다)
- Then  400과 `code: "VALIDATION"`을 받는다
- When  웹이 아닌 경로로 입력 포트(`RequestPostcardCommand`)를 연령 확인 없이 부른다
- Then  외부 전송 동의 거절과 같은 `PostcardConsentRequiredException`으로 거절된다
- Then  네 경우 모두 엽서 행, 회원당·전체 사용 횟수, 복사한 사진 파일이 늘지 않는다
- When  생성 작업을 한 번 돌린다
- Then  생성기에 요청이 가지 않는다
- When  그 뒤 `adultConfirmed: true`를 더해 보낸다
- Then  202와 `status: "PROCESSING"`을 받는다

#797-S10 동의 화면 [직접]
- Given 개발 서버의 우체통 화면에서 엽서 만들기를 연다
- Then  외부 전송 동의 아래에 "만 18세 이상이에요" 확인이 보인다
- Then  그 옆에 "AI 엽서는 만 18세 이상만 만들 수 있어요" 안내가 보인다. 만 14~17세 회원이 버튼이 켜지지 않는 이유를 알 수 있게 한다
- 둘 다 체크해야 요청 버튼이 켜지고 요청 본문에 `adultConfirmed: true`가 실리는 것은 [테스트: `frontend/tests/postcard-api.test.ts` #129-S4]가 확인한다

## 7. 실제 서비스로 확인 (#797-R1·R2)

#797-S11 실제 Gemini [직접]
- Given 1~5단계를 배포한 개발 서버의 `.env`에 생성기 `gemini`와 유료 등급 프로젝트의 Gemini API 키를 넣었다
- When  #103-S7과 같은 네 요청(글만, 글과 사진, 사진만, 음성과 설명)으로 엽서를 하나씩 만든다
- Then  넷 다 1분 안에 `COMPLETED`가 되고, 가로 수채화풍이다. 받은 크기는 1264×848(약 3:2)이다. 사진이 있으면 털색·무늬가 사진 속 아이와 닮았다
- Then  그림에 사진 속 이름표 글자 같은 글자가 없다
- Then  응답의 `usage` 토큰으로 계산한 네 장의 비용이 장당 약 $0.046 수준이고, 결제 계정에 월 $70 예산 알림이 있다
- Then  다음 날 결제 화면의 비용이 `usage`로 계산한 값과 맞다. 결제 화면은 사용량이 늦게 반영될 수 있다
- When  같은 아이를 자세·배경·보이는 쪽이 크게 다르게 찍은 사진 두 장을 참고로 넣어 API를 직접(curl) 한 번 부른다. 2026-12-06 시험은 두 사진이 비슷해 두 번째 사진이 반영됐는지 판단하지 못했다
- Then  그림이 두 사진의 특징을 함께 따르는지 보고, 결과를 #127에 넘긴다

## 범위 밖
- 엽서 그림에 프로필 사진을 쓰거나 사진을 여러 장 넘기도록 포트를 바꾸는 것: #127. 이번에는 여러 장을 받을 수 있는지만 확인한다
- 앱 날짜(한국 자정)와 제공사 한도 날짜를 맞추는 코드: Gemini 유료 등급은 하루 무료 한도가 아니라 사용량 과금이라 필요 없다
- 자동 재시도, 실패 안내: #128
- Batch API(장당 반값): 엽서는 1분 안에 받아야 해서 쓰지 않는다

## 작업 순서
Gemini는 연령 확인과 새 고지가 들어간 뒤에 켠다. 그래서 어댑터를 먼저 더하되 기본 생성기는 `fake`로 두고, Cloudflare 삭제와 운영 설정은 4단계에서 한다. 백엔드 명령은 `backend/`에서, 프론트 명령은 `frontend/`에서 실행한다.

1. Gemini 어댑터 — #797-S1, #797-S2, #797-S3, #797-S4
   - 파일: `postcard/adapter/out/ai/GeminiPostcardImageAdapter.java`, `GeminiImageProperties.java`(`pawmento.postcard.gemini.api-key`·`model`), `application.yml`, `GeminiPostcardImageAdapterTest.java`, 생성기 전환 시나리오 테스트
   - 지금 Cloudflare 어댑터의 그림 검사(지원 형식 PNG·JPEG, 끝 표시, `ImageIO`로 열리는지)를 Gemini 어댑터로 옮긴다
   - `CloudflarePostcardImageAdapterTest`가 확인하는 프롬프트 동작을 Gemini 테스트로 옮긴다. 테스트 이름의 기존 번호와 예외 이름은 그대로 둔다: #125-S4(질문 전체를 넣고 큰따옴표는 작은따옴표로, 답변 앞 1,000자, 일기 문구 없음), #512-S2(사진이 없으면 품종 없이 종으로만), #85-S18(새 동물 종류의 영어 표현), `#103-S7 [경계]` 긴 글 자르기(두 칸 문자를 반으로 나누지 않음)
   - #512-S1(생성기는 요청 때의 종과 설명만 받음)은 `PostcardWorkScenarioTest`에 있어 그대로 둔다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.*'`
2. 만 18세 이상 확인 — #797-S9, #797-S10
   - 백엔드 파일: `RequestPostcardRequest.java`(`adultConfirmed`), `PostcardController.java`(커맨드로 넘김), `RequestPostcardCommand`, `RequestPostcardService.java`, `Postcard` 도메인의 동의 확인
   - 백엔드 테스트: `PostcardScenarioSupport.java`, `QuestionAnswerPostcardScenarioSupport.java`(요청 JSON과 커맨드), 커맨드를 직접 만드는 `PostcardScenarioTest.java`(#103-S2의 포트 직접 호출과 요청 JSON), `PostcardArchiveScenarioTest.java`, `PostcardPetDeletionScenarioTest.java`, postcard 패키지 밖에서 엽서를 요청하는 `pet/PetProfilePhotoScenarioTest.java`
   - 프론트엔드 파일: `features/postcard/api/postcardApi.ts`(요청 타입), `features/postcard/utils/mailboxMemory.ts`(초안 검증과 요청 본문), `ServerMailboxScreen.tsx`(동의 영역, 다시 만들기 때 체크 해제), `tests/postcard-api.test.ts`(#129-S4, #129-S7)
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.*' --tests 'com.pawmento.pet.PetProfilePhotoScenarioTest'`, `node --experimental-strip-types --test tests/postcard-api.test.ts`
3. 약관·동의 문구와 국외 이전 — #797-S6, #797-S7, #797-S8
   - 2단계와 3단계가 둘 다 `mailboxMemory.ts`와 `tests/postcard-api.test.ts`를 고치므로, 2단계를 커밋한 뒤 시작한다
   - 파일: `frontend/features/postcard/utils/mailboxMemory.ts`, `frontend/tests/postcard-api.test.ts`, `frontend/features/legal/serviceTerms.ts`, `frontend/features/legal/privacyConsent.ts`, `frontend/features/legal/privacyPolicy.ts`(국외 이전 항목), `docs/legal/service-terms.md`, `docs/legal/privacy-consent.md`(수신처 표와 국외 이전 항목)
   - 이용약관 제9조의2는 네 곳을 고친다: ①의 보내는 정보에 빠진 "추가 설명"을 더한다. ①의 외부 AI 서비스를 Google(Gemini API)로 바꾼다. ③에 오용 감시를 위한 55일 보관을 더한다. "AI 엽서는 만 18세 이상만 요청할 수 있다"를 더한다. 초안의 근거 목록(`service-terms.md:121`)의 Cloudflare도 바꾼다
   - 공개 처리방침(`privacyPolicy.ts`)의 `version`과 날짜는 이 단계를 머지하는 날에 따라 정한다. 지금 공고일·시행일은 다른 약관과 함께 쓰는 `LEGAL_EFFECTIVE_DATE`(2026-12-10)다
     - 2026-12-10 전에 머지하면 아직 시행 전인 문서를 고치는 것이라 `version`(1)과 날짜를 그대로 둔다. 본문 제12조의 7일 전 공지도 해당하지 않는다
     - 2026-12-10 이후에 머지하면 파일 머리 주석(`:2`)대로 `version`을 2로 올리고, 처리방침만 공고일(`announcedOn`, 머지일)과 시행일(`effectiveOn`, 공고일 7일 뒤)을 따로 둔다
   - 이용약관 버전(서버 `ConsentPolicy`의 `TERMS_OF_SERVICE` 1)과 가입 때 받는 개인정보 동의 문서 버전(1)은 [정한 것](#정한-것)대로 올리지 않는다
   - 확인: `node --experimental-strip-types --test tests/postcard-api.test.ts`, #797-S7과 #797-S8의 `git grep`
4. Cloudflare 어댑터 지우기, 운영 설정과 배포 문서 — #797-S5
   - 파일: `CloudflarePostcardImageAdapter.java`, `CloudflareImageProperties.java`, `CloudflarePostcardImageAdapterTest.java`, `application.yml`의 `cloudflare` 설정, `.env.prod.example`, `compose.prod.yaml`(Cloudflare 변수 세 개 삭제, `GEMINI_API_KEY`, 상한 기본 100), `docs/deploy.md`
   - `docs/deploy.md`의 AI 엽서 절을 Gemini로 바꾼다. 배포할 때 서버 `.env`에서 `PAWMENTO_POSTCARD_GENERATOR`를 `gemini`로 바꾸고 `GEMINI_API_KEY`를 넣는다. `CLOUDFLARE_ACCOUNT_ID`, `CLOUDFLARE_AI_TOKEN`, `PAWMENTO_POSTCARD_CLOUDFLARE_MODEL`, `PAWMENTO_POSTCARD_DAILY_LIMIT_TOTAL`(20)은 지운다. 생성기 값이 `cloudflare`로 남으면 맞는 생성기가 없어 백엔드가 시작하지 않는다고 적는다. 되돌릴 때는 생성기를 `fake`로 둔다
   - `docs/testing-coverage.md`의 postcard 절을 고친다
     - 지운 테스트를 남은 검사로 가리키는 기존 줄(`:797-799`, `:805-806`)을 Gemini 테스트로 바꾼다
     - 계속 확인할 동작은 새 검사와 하나씩 잇는다: 그림 없음·알 수 없는 바이트·잘린 JPEG(#797-S3), 생성기 선택(#797-S2), 설명 전달과 1단계에서 옮긴 프롬프트 시나리오
     - 어댑터와 함께 없어지는 동작은 자동 확인에서 빠진다고 적는다: 사진 511px 축소, Cloudflare 계정 ID·토큰과 오류 번호, PNG 응답
   - `PostcardSchemaUpgradeTest`의 `cloudflare` 행은 그대로 둔다. 과거 값이 스키마 갱신 뒤에도 남는지 보는 테스트이고, #797-S4가 그런 행의 처리를 확인한다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.*'`, #797-S5의 `docker compose ... config`
5. 기존 계획 문서 고치기
   - 고칠 곳마다 `(고침 #797: …)`을 붙이고, 기존 시나리오 번호는 그대로 둔다
     - `docs/postcard/generate.md`
       - 선행 조건(`:10`)
       - #103-S1·S2의 요청 예시(`:18`, `:32`)와 API 표(`:219`)에 `adultConfirmed`
       - #103-S7(Cloudflare 실제 확인)은 지난 확인으로 두고 #797-S11을 가리킨다
       - 데이터 구조의 `generator` 값(`:249`), 범위 밖의 동의 안내(`:264`)
       - 작업 순서 7단계(`:295-297`)는 지난 구현 이력으로 표시한다
       - 정한 것의 생성기·하루 상한·모델과 출력 규격(`:338`, 1248×832 → 1264×848)
     - `docs/postcard/question-answer-source.md`
       - 질문 답변 요청 예시(`:15-19`)에 `adultConfirmed`
       - #125-S4와 #512-S1·S2의 "Cloudflare 어댑터·프롬프트"(`:48`, `:108-109`)
       - 작업 순서의 파일·확인 명령(`:100-112`)
       - 참고의 Cloudflare 프롬프트 설명(`:141`). 원래 일기 문구는 `CloudflarePostcardImageAdapter.java:169`, 자르기는 `:183-188`이었다
     - `docs/postcard/mailbox-screen.md`
       - #129-S4의 전송 대상(`:53`), 연령 확인 체크, 요청 본문(`:57`, `:60`)
       - #129-S7 다시 만들기(`:96-98`): 동의와 연령 확인이 모두 체크되지 않은 상태로 열리고, 새 요청 본문에 `adultConfirmed: true`
       - 정한 것의 전송 대상(`:157`)
   - #852 리뷰에서 나온 것을 반영한다(#880)
     - "반려동물 종"을 pet 화면과 같은 "반려동물 종류"로 통일한다. 이 계획의 #797-S6과 #797-S8은 `(고침 #797: …)`로 고친다. 고칠 곳은 엽서 요청 동의 문구 `postcardConsentNotice`(`frontend/features/postcard/utils/mailboxMemory.ts`)와 #129-S4 테스트의 기대값(`frontend/tests/postcard-api.test.ts`), 국외 이전 표 두 곳(`frontend/features/legal/privacyPolicy.ts`, `docs/legal/privacy-consent.md`), `docs/postcard/mailbox-screen.md`의 동의 문구 설명(#129-S4 `:53`, 정한 것 `:159`), `docs/legal/service-terms.md`의 참고 목록(`:123`), `docs/postcard/generate.md`(`:97`, `:245`, `:308`, `:319`, `:320`), `docs/postcard/question-answer-source.md`(`:125`)이다.
     - Gemini로 보내는 것이 처리 위탁인지 제3자 제공인지 확인하지 못했다는 점을 [가정](#가정)의 국외 이전 항목과 `docs/legal/service-terms.md`의 '확인할 것' 9에 적는다. 이번에 고지한 정책 집행용 모델 학습과 Google 직원 열람은 Google 자신의 목적이라 제3자 제공으로 볼 여지가 있다. 제3자 제공으로 판단되면 엽서를 요청할 때 제3자 제공 동의와 국외 이전 별도 동의(개인정보 보호법 제28조의8 제1항 제1호)를 받도록 동의 문구를 늘린다. 제3자 제공 동의에는 개인정보 보호법 제17조에 따라 제공받는 자, 제공 목적, 제공 항목, 보유·이용 기간, 동의를 거부할 권리와 거부할 때의 불이익을 적는다. 처리방침 제4조(개인정보의 제3자 제공, `privacyPolicy.ts:89`)와 `privacy-consent.md`의 해당 항목에도 Google을 제공받는 자로 적는다. 국외 이전 별도 동의를 받을 때는 개인정보 보호법 제28조의8 제2항에 따라 개인정보가 이전되는 나라, 시기와 방법, 이전받는 법인의 명칭과 연락처, 이전 거부 방법·절차와 효과도 미리 안내한다. 운영 결제 계정에 적용되는 Google 계약과 실제로 개인정보를 이전받는 법인을 확인해 고지에 반영한다([Google 계약 법인 안내](https://cloud.google.com/terms/google-entity) 참고). 제3자 제공 동의나 국외 이전 별도 동의가 빠진 요청을 서버가 외부로 보내지 않는지 확인하는 테스트를 후속 작업에 포함한다. (PR #884 리뷰)
     - 확인: `node --experimental-strip-types --test tests/postcard-api.test.ts`가 통과하고, 레포 루트에서 `git grep -n -E '반려동물[ ]종([^류]|$)|,[ ]종을|,[ ]종이' -- docs frontend/features`를 실행하면 이 #880 항목의 표기 통일 설명만 나온다.
   - 확인: `git grep -n -i cloudflare -- docs/postcard ':!docs/postcard/gemini-generator.md'`에 고침 표기와 지난 구현·결정의 근거 말고는 나오지 않는다. 문서의 설정 이름·기본값이 `application.yml`과 같다

## 정한 것
- Gemini API 추가 약관은 만 18세 이상만 쓸 수 있고, 만 18세 미만이 쓸 가능성이 높은 앱에 넣지 않는다고 정한다. PawMento는 만 14세 이상 가입이라, 엽서 요청마다 "만 18세 이상" 확인을 받아 이 기능만 만 18세 이상에게 연다. 가입 연령을 올리지 않고, Cloudflare(연령 조항 없음)에 머물지 않고, OpenAI(만 19세 미만은 보호자 동의 필요)로 가지 않는다. Google이 이 방식을 공식으로 인정하는지는 확인하지 못해 약관 해석의 위험은 남는다. (2026-12-06 담당자 결정)
- 외부 AI 수신처 표(`PROCESSOR_ROWS`)를 고쳐도 가입 때 받는 개인정보 동의 문서 버전(1)은 올리지 않는다. 지금은 개발 서버이고, 운영 서버로 옮길 때 데이터를 초기화하므로 다시 동의를 받을 기존 회원이 없다. (2026-12-06 담당자 결정)
- 같은 이유로 이용약관 제9조의2를 고쳐도 이용약관 버전(서버 `ConsentPolicy`의 `TERMS_OF_SERVICE` 1, `serviceTerms.ts`의 `version`)은 올리지 않는다. `legalDocument.ts:2`와 `serviceTerms.ts:2` 주석의 버전 규칙은 이번에 적용하지 않는다. (2026-12-07 담당자 결정)
- 국외 이전 공개는 이 이슈에서 한다(3단계). Cloudflare 때부터 처리방침에 국외 이전 항목이 없었는데, Gemini 약관은 Google 시설이 있는 나라에 잠시 저장될 수 있다고 적어 외국 저장이 분명해졌기 때문이다. (2026-12-06 담당자 결정)
- Cloudflare 어댑터와 설정은 지운다. 생성기를 되돌리려면 요청마다 받는 동의 문구와 약관도 함께 바꿔야 해서 설정만으로 되돌릴 수 없고, 필요하면 git에서 다시 살린다. 지운 뒤 `generator` 설정 값은 `fake`와 `gemini`다. (2026-12-06 담당자 결정)
- 모델은 `gemini-nano-banana-2.1`로 정한다. 새 프로젝트에 추천되는 안정(Stable) 모델이다. 2026-12-06 시험에서 사고 토큰과 글 출력까지 더한 실제 장당 비용이 약 $0.046으로, `gemini-3.1-flash-image`(약 $0.069)보다 약 33% 쌌다. 다섯 요청에서 글자·테두리를 그리지 말라는 지시를 한 번도 어기지 않았고, 한국어 일기의 "현관"을 한국식 현관으로 그린 것도 이 모델뿐이었다. 응답은 14~26초로 `gemini-3.1-flash-image`(8~10초)보다 느리지만 60초 제한 안이다. `gemini-3-pro-image`는 사진과 가장 닮았지만 장당 약 $0.14이고 다섯 장 중 네 장에서 지시를 어겨(이름표 글자 3, 테두리 1) 쓰지 않는다. 참고 사진 한도(캐릭터 4장)는 #127에도 맞다. 모델은 설정 `pawmento.postcard.gemini.model`로 두어, 나중에 바꿔도 코드를 고치지 않는다. (2026-12-06 담당자 결정)

## 가정
- Interactions API(`POST /v1beta/interactions`)를 Java `RestClient`로 직접 부른다. Google GenAI SDK는 더하지 않는다. 지금 어댑터도 `RestClient`이고, 테스트는 `MockRestServiceServer`로 같은 방식을 쓴다.
- 요청마다 `store: false`를 보낸다. 기본값(`store: true`)이면 유료 등급에서 요청과 결과를 55일 동안 프로젝트에 저장하고 AI Studio 로그에서 볼 수 있다. 이 저장은 오용 감시 기록과 별개다.
- 그림은 `aspect_ratio: 3:2`, `image_size: 1K`로 요청한다. 2026-12-06 시험에서 받은 크기는 1264×848(약 3:2)이었다. 지금 Cloudflare는 1248×832(정확히 3:2)다. 응답의 그림은 JPEG이고, 받은 `mime_type` 그대로 저장한다.
- 요청에는 공식 문서 예시와 같은 `Api-Revision: 2026-05-20` 헤더를 보낸다. 헤더의 뜻은 문서에서 확인하지 못했다. 어댑터는 2026-12-06 시험에서 이 헤더로 받은 응답 모양(`steps[].content[]`)을 기준으로 읽는다.
- 프롬프트에 "사진 속 이름표를 포함해 어떤 글자도 그리지 않는다"(`Do not draw any text from the photo, including name tags.`)를 더한다. 시험에서 사진의 이름표 글자가 그림에 옮겨진 적이 있다.
- 사진은 media 썸네일(최대 512px JPEG)을 그대로 보낸다. Cloudflare용 511px 축소는 Gemini에 필요 없다.
- 시간 제한은 지금처럼 연결 5초, 읽기 60초다. 자동 재시도는 하지 않는다.
- 생성기를 `gemini`로 바꾼 뒤 생성 작업이 대기 중인 `cloudflare` 엽서를 처리하면, 지금 규칙대로 외부로 보내지 않고 `FAILED`로 바꾸며 회원당 횟수를 돌려준다([정한 것](generate.md#정한-것)).
- 공통 Spring 테스트는 생성기 설정을 고정하지 않아 기본값 `fake`로 뜬다. Gemini 선택을 보는 테스트(#797-S2)만 테스트 설정으로 `gemini`를 지정한다.
- 예산 알림은 Google Cloud 결제에서 월 $70로 둔다. 하루 100장을 다 쓰면 실제 장당 약 $0.046으로 하루 약 $4.6, 한 달 약 $137이므로 절반을 넘으면 알린다. 그림 토큰만 센 단가($0.0336)로 잡으면 약 35% 적게 잡힌다. 알림은 요청을 막지 않고, 서버의 하루 상한이 막는다. 알림은 키를 발급하는 담당자가 만든다.
- 키는 Cloudflare 토큰처럼 서버 `.env`의 `GEMINI_API_KEY`에 두고 `compose.prod.yaml`이 넘긴다. 키는 Gemini API만 부를 수 있게 제한한다.
- 키는 Gmail 발송·Google 로그인과 다른 엽서 전용 Google 계정과 프로젝트에서 발급한다. 약관 위반으로 판단돼 계정이 막혀도 엽서 기능만 멈추게 하기 위해서다. 키가 막히면 엽서는 `FAILED`가 되고 회원당 횟수가 돌아온다.
- 국외 이전은 개인정보 보호법 제28조의8 제1항 제3호 가목(회원과의 계약 이행에 필요한 처리 위탁·보관)을 근거로 하고, 처리방침에 공개한다. 엽서는 회원이 직접 요청하는 기능이기 때문이다. 그래서 국외 이전 동의를 따로 받지 않는다. Google은 저장하는 나라를 밝히지 않아 "Google 시설이 있는 나라(미국 등)"로 적는다. 이 표현으로 충분한지는 확인하지 못했다. Gemini로 보내는 것이 처리 위탁인지 제3자 제공인지는 확인하지 못했다. 고지한 정책 집행용 모델 학습과 Google 직원 열람은 Google 자신의 목적이라 제3자 제공으로 볼 여지가 있다. 제3자 제공으로 판단되면 엽서를 요청할 때 제3자 제공 동의와 국외 이전 별도 동의(개인정보 보호법 제28조의8 제1항 제1호)를 받도록 동의 문구를 늘린다. 제3자 제공 동의에는 개인정보 보호법 제17조에 따라 제공받는 자, 제공 목적, 제공 항목, 보유·이용 기간, 동의를 거부할 권리와 거부할 때의 불이익을 적는다. 처리방침 제4조(개인정보의 제3자 제공, `privacyPolicy.ts:89`)와 `privacy-consent.md`의 해당 항목에도 Google을 제공받는 자로 적는다. 국외 이전 별도 동의를 받을 때는 개인정보 보호법 제28조의8 제2항에 따라 개인정보가 이전되는 나라, 시기와 방법, 이전받는 법인의 명칭과 연락처, 이전 거부 방법·절차와 효과도 미리 안내한다. 운영 결제 계정에 적용되는 Google 계약과 실제로 개인정보를 이전받는 법인을 확인해 고지에 반영한다([Google 계약 법인 안내](https://cloud.google.com/terms/google-entity) 참고). 제3자 제공 동의나 국외 이전 별도 동의가 빠진 요청을 서버가 외부로 보내지 않는지 확인하는 테스트를 후속 작업에 포함한다. (#852 리뷰) (PR #884 리뷰)
- 연령 확인은 생성기와 상관없이 모든 엽서 요청에 받는다. 실패한 엽서를 다시 만들 때도 다시 받는다. 생년월일은 받거나 저장하지 않고, 요청마다 받는 동의처럼 엽서에도 따로 저장하지 않는다.

## 참고
- 모델: `gemini-nano-banana-2.1`은 Nano Banana 2(`gemini-3.1-flash-image`)의 후속이고 새 프로젝트에 추천되는 안정(Stable) 모델이다. `gemini-3.1-flash-lite-image`는 참고 사진 여러 장에 맞춰져 있지 않다. 만든 그림에는 모두 SynthID 워터마크가 들어간다([이미지 생성](https://ai.google.dev/gemini-api/docs/image-generation), [모델](https://ai.google.dev/gemini-api/docs/models/gemini-nano-banana-2.1), 2026-12 기준)
- 참고 사진: Nano Banana 2.1과 3.1 Flash Image는 한 요청에 최대 14장을 섞을 수 있다. 그중 물체는 최대 10장, 캐릭터(같은 인물·동물을 유지)는 최대 4장이다. 원본 사진과 프로필 사진 두 장은 캐릭터 한도 안이다. Vertex AI 문서는 파일 하나를 인라인 7MB까지로 적는다([이미지 생성 – 14장](https://ai.google.dev/gemini-api/docs/image-generation#use-14-images), [Vertex 3.1 Flash Image](https://docs.cloud.google.com/vertex-ai/generative-ai/docs/models/gemini/3-1-flash-image))
- 가격(Standard, 출력 이미지 토큰 과금): `gemini-nano-banana-2.1`은 100만 토큰당 $30이고 1K 한 장이 1,120토큰이라 약 $0.0336이다. `gemini-3.1-flash-image`는 100만 토큰당 $60이라 1K 약 $0.067이다. 입력은 100만 토큰당 각각 $1.50, $0.50이고, 글 출력(사고 토큰 포함)은 각각 $7.50, $3이다. 응답 `usage`에는 그림 토큰(1K 1,120개) 말고도 글 출력과 사고 토큰이 따로 잡혀, 실제 장당 비용은 그림 단가보다 크다. 이미지 모델은 무료 등급에서 쓸 수 없다([가격](https://ai.google.dev/gemini-api/docs/pricing), 2026-12 기준)
- 유료 등급: 결제 계정이 연결된 Cloud 프로젝트로 부를 때만 유료 등급이다. 유료 등급에서는 프롬프트(사진 포함)와 결과를 제품 개선에 쓰지 않는다. 다만 금지 사용 감시와 법적 공개를 위해 일정 기간 기록하고, Google 시설이 있는 나라에 잠시 저장·캐시될 수 있다([추가 약관](https://ai.google.dev/gemini-api/terms) Paid Services, 2026-03-23 시행)
- 오용 감시 기록은 프롬프트, 함께 보낸 내용, 결과를 55일 동안 보관한다. 안전 필터에 걸리면 권한을 받은 Google 직원이 볼 수 있고, 정책 집행용 모델 말고는 학습에 쓰지 않는다([오용 감시](https://ai.google.dev/gemini-api/docs/usage-policies))
- Interactions API는 2026-06에 정식이 됐고 새 프로젝트에 추천된다. `generateContent`는 레거시지만 계속 지원된다. `store`의 기본값은 `true`이고, 유료 등급에서 55일 보관한다(AI Studio에서 7·14·28·55일로 줄일 수 있다)([Interactions API](https://ai.google.dev/gemini-api/docs/interactions))
- 이용 연령: 추가 약관은 만 18세 이상만 쓸 수 있고 만 18세 미만이 쓸 가능성이 높은 앱에 넣지 않는다고 정한다. EEA·스위스·영국 사용자에게는 유료 등급만 쓸 수 있다([추가 약관](https://ai.google.dev/gemini-api/terms) Age Requirements, Use Restrictions). Vertex AI도 Google Cloud 서비스별 약관의 생성형 AI 서비스 조항(d. Age Restrictions)에 같은 제한이 있다([서비스별 약관](https://cloud.google.com/terms/service-terms)). OpenAI는 미성년자가 보호자 동의 없이 쓰지 못하게 하고([Services Agreement](https://openai.com/policies/services-agreement/)), Cloudflare 개발자 플랫폼 약관에는 연령 조항이 없다([약관](https://www.cloudflare.com/service-specific-terms-developer-platform/), 2026-12 기준)
- 국외 이전: 개인정보는 다섯 경우(별도 동의, 법률·조약, 계약 이행을 위한 처리 위탁·보관, 인증, 동등성 인정)에만 국외로 옮길 수 있다. 계약 이행을 근거로 하면 이전 근거와 제28조의8 제2항의 사항(항목, 나라·시기·방법, 이전받는 자와 연락처, 목적과 보유 기간, 거부 방법·절차와 효과)을 처리방침에 공개한다(개인정보 보호법 제28조의8, 시행령 제31조 제1항 제2호, [개인정보위 국외이전 안내](https://pipc.go.kr/np/default/page.do?mCode=D060040010))
- 약관 위반의 결과: Google은 언제든 이유와 상관없이 API 접근을 끊을 수 있고(제8조), 사업자는 약관 위반이나 최종 이용자의 오용에서 생긴 제3자 소송에서 Google을 방어하고 배상한다(제9조 c)([Google APIs Terms](https://developers.google.com/terms)). 금지 사용 위반이 심각하면 Gemini API와 다른 Google 서비스까지 막을 수 있다([오용 감시](https://ai.google.dev/gemini-api/docs/usage-policies))
