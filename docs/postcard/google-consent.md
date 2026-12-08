# 엽서 요청 때 Google 제3자 제공 동의와 국외 이전 동의 받기

관련 이슈: [#892](https://github.com/likelion-backendschool-9th/pawmento/issues/892) (상위 [#797](https://github.com/likelion-backendschool-9th/pawmento/issues/797)). 기존 계획: [Gemini 생성기](gemini-generator.md), [우체통 화면](mailbox-screen.md), [엽서 생성](generate.md)

## 한눈에
- 끝나면: 엽서 요청 화면에서 Google에 대한 제3자 제공 동의, 국외 이전 동의, 만 18세 이상 확인을 각각 체크해야 요청 버튼이 켜진다. 서버는 셋 중 하나라도 빠지거나 동의 문구 버전이 다르면 횟수를 차감하지 않고, 저장하지 않고, Gemini로 보내지 않는다. 엽서에는 동의한 문구의 버전과 시각이 남는다. 새 동의 없이 접수돼 대기 중이던 엽서는 Gemini로 가지 않고 `FAILED`가 되며 회원당 횟수가 돌아온다. 처리방침 제4조에 Google이 제공받는 자로 들어가고, 제5조의2의 국외 이전 근거가 별도 동의(제28조의8 제1항 제1호)로 바뀐다. 이전받는 자·연락처·이전 국가는 요청 화면과 처리방침이 같은 값을 쓴다. 이전 백엔드로 되돌릴 때는 생성기를 `fake`로 바꾼다.
- 결정 필요: 없음
- 선행 조건: 3단계(고지 문구) 전에 담당자가 Gemini API 결제 계정의 청구지와 인보이스 발행 법인을 확인한다. 고지에 적을 법인 이름이 여기서 정해진다([정한 것](#정한-것))
- 실제 회원 자료 전송 조건: #892 배포 전까지 개발 서버는 가상 데이터만 Gemini로 보낸다. 실제 회원 자료는 새 처리방침이 시행되고, 배포한 서버가 동의 없는 요청을 외부로 보내지 않는 것(#892-S3·S5)을 확인하고, 고지할 법인·국가를 확정한 뒤부터 보낸다([정한 것](#정한-것))
- 규모: 5단계

## 1. 동의 고지와 화면 (#892-R1)
엽서 요청 화면에 Google 제3자 제공 동의, 국외 이전 동의, 만 18세 이상 확인이 각각 따로 있다. 제3자 제공 동의는 제17조 제2항의 다섯 항목을, 국외 이전 동의는 제28조의8 제2항의 다섯 항목을 보여 준다.

#892-S1 고지 항목 [테스트]
- Given 우체통 작성 화면에 일기 하나를 골랐다
- When  화면이 쓰는 동의 고지(`mailboxMemory.ts`)를 읽는다
- Then  제3자 제공 동의 고지에 제공받는 자(Google Cloud Korea LLC, Google Asia Pacific Pte. Ltd., Google LLC), 이용 목적(엽서 그림 생성, Google의 오용 감시), 항목(다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류), 보유·이용 기간(오용 감시 기록 55일), 거부할 권리와 불이익("동의하지 않을 수 있어요. 동의하지 않으면 AI 엽서를 만들 수 없어요")이 있다
- Then  이용 목적의 오용 감시 설명에 55일 보관, 정책 집행용 모델 학습, 안전 필터에 걸린 내용의 Google 직원 열람이 있다
- Then  국외 이전 동의 고지에 항목, 나라("미국, 대만, 일본, 말레이시아, 싱가포르, 아일랜드, 네덜란드, 독일, 벨기에, 덴마크, 핀란드, 노르웨이, 영국, 칠레 및 그 밖에 Google 또는 그 대리인의 시설이 있는 나라"와 처리 지역을 Google이 정해 미리 특정할 수 없다는 설명, Google 데이터센터 위치 링크), 시기와 방법("엽서를 요청할 때 네트워크로 보내요"), 이전받는 자와 연락처(제공받는 자와 같은 세 법인, `googlekrsupport@google.com`), 목적과 보유 기간, 거부 방법·절차·효과("체크하지 않으면 보내지 않아요. 그러면 AI 엽서를 만들 수 없어요")가 있다
- Then  고지의 제공받는 자·이전받는 자, 연락처, 이전 국가는 처리방침 제4조·제5조의2가 쓰는 공통 상수와 같은 값이다
- Then  세 확인(제3자 제공, 국외 이전, 만 18세 이상) 중 하나라도 체크하지 않은 일곱 조합에서는 요청이 0번 나간다
- Then  셋 다 체크하면 요청 본문이 `{ source, thirdPartyConsent: true, overseasTransferConsent: true, adultConfirmed: true, consentVersion: 1 }`이다

#892-S2 눈에 띄는 표시 [직접]
- Given 개발 서버에 1~3단계를 배포했다
- When  휴대폰 폭(390px) 브라우저로 엽서 작성 화면을 열고 기억을 뽑는다
- Then  선택한 기록 아래에 접힌 "이용약관 및 개인정보 안내"가 보이고, 두 동의와 만 18세 이상 확인이 처음에는 모두 해제돼 있다
- When  "이용약관 및 개인정보 안내"를 펼친다
- Then  서비스 이용약관 링크가 보인다. 두 고지의 제공받는 자, 이용 목적, 보유·이용 기간은 굵은 글씨로 구분되고 각 고지 뒤에 거부할 수 있다는 문장과 거부하면 AI 엽서를 만들 수 없다는 문장(#892-S1의 문구)이 보인다. (고침 #966: 기록을 먼저 보여 주고 동의 안내는 펼쳐 읽도록 변경)

## 2. 동의가 빠진 요청 거절 (#892-R2)
두 동의와 연령 확인 중 하나라도 빠진 요청은 서버가 거절한다. 횟수를 차감하지 않고, 저장하지 않고, 외부로 보내지 않는다.

#892-S3 거절 [테스트]
- Given 회원의 오늘 남은 엽서 횟수가 3이다
- When  일기 원본으로 `thirdPartyConsent`, `overseasTransferConsent`, `adultConfirmed` 중 하나를 `false`로 두거나 빼고 `POST /api/v1/postcards`를 보낸다
- Then  HTTP 400 `VALIDATION`을 받는다
- Then  엽서 행, 회원 사용량, 전체 사용량, 원본 사진 복사본이 늘지 않고 생성기가 불리지 않는다
- When  입력 포트를 직접 불러 세 확인 중 하나를 `false`로 넘긴다
- Then  `PostcardConsentRequiredException`이 나고 위와 같이 아무것도 늘지 않는다
- 기존 `PostcardScenarioTest`의 #797-S9 테스트에 경우를 더하고 이름을 `#892-S3`으로 바꾼다. 테스트 수는 늘지 않는다

## 3. 동의 버전과 시각 기록 (#892-R3)
엽서에 동의한 문구의 버전과 시각을 남긴다. 고지 사항이 바뀌면 버전을 올려 새로 동의받는다(제17조 제2항 후단, 제28조의8 제3항).

#892-S4 기록과 옛 버전 거절 [테스트]
- Given 서버의 엽서 동의 버전이 1이다
- When  세 확인과 `consentVersion: 1`로 엽서를 요청한다
- Then  HTTP 202를 받고, 엽서 행의 `consent_version`이 1이고 `consented_at`이 서버가 요청을 받은 시각이다
- When  `consentVersion: 2`(형식은 맞지만 서버와 다른 버전)로 요청한다
- Then  HTTP 400 `VALIDATION`을 받고 #892-S3처럼 아무것도 늘지 않는다
- When  `consentVersion: 0`이나 버전 없이 요청한다
- Then  HTTP 400 `VALIDATION`을 받고 #892-S3처럼 아무것도 늘지 않는다

## 4. 새 동의 없는 대기 엽서 (#892-R4)
새 동의 없이 접수돼 대기 중인 엽서는 외부로 보내지 않고 `FAILED`가 되며 회원당 횟수가 돌아온다.

#892-S5 대기 엽서 실패 처리 [테스트]
- Given 생성기 `gemini`로 접수돼 `PROCESSING`인 엽서 행 둘이 있다. 하나는 `consent_version`이 비었고, 하나는 현재보다 낮은 버전(테스트에서는 0)이다
- When  생성 작업이 대기 엽서를 처리한다
- Then  둘 다 `FAILED`가 되고 Gemini 요청이 0번 나간다
- Then  회원 사용량이 두 장만큼 돌아오고 원본 사진 복사본이 지워진다
- #797-S4(`GeminiPostcardScenarioTest`)와 같은 실패 경로를 쓴다

## 5. 처리방침과 약관 (#892-R5)
처리방침 제4조(제3자 제공)에 Google을 적고, 제5조의2(국외 이전)의 이전 근거와 목적을 바꾼다. 이용약관 제9조의2와 수신처 표도 맞춘다.

#892-S6 법적 문서 [명령]
- Given 4단계를 마쳤다
- When  레포 루트에서 `git grep -n -E "제28조의8 제1항 제3호|계약 이행에 필요한" -- frontend/features/legal docs/legal`을 실행한다
- Then  옛 근거를 가리키는 줄이 `(고침 #892: …)` 표기 말고는 나오지 않는다
- When  `privacyPolicy.ts`의 제4조와 제5조의2, `serviceTerms.ts`의 제9조의2를 읽는다
- Then  제4조에 세 법인(Google Cloud Korea LLC, Google Asia Pacific Pte. Ltd., Google LLC)이 제공받는 자로, 제5조의2에 근거 "별도 동의(제28조의8 제1항 제1호)"와 목적 두 가지(그림 생성, 오용 감시)가, 제9조의2에 요청마다 받는 두 동의가 있다
- Then  제4조 표의 머리가 "제공받는 자, 제공 목적, 제공 항목, 보유 및 이용기간"이고, 제5조의2 표의 머리가 "관련 근거, 이전하는 개인정보 항목, 이전 국가, 이전 시기 및 방법, 이전받는 자, 개인정보 이용 목적, 보유 및 이용 기간"이다(개인정보위 작성지침 양식)
- Then  제공받는 자·이전받는 자 칸에 "등"으로 줄인 법인 이름이 없다
- Then  제4조·제5조의2의 법인·연락처·이전 국가가 요청 화면과 같은 공통 상수에서 온다(#892-S1 테스트가 값 일치를 확인)

## 범위 밖
- 오용 감시가 제3자 제공인지 법률 자문으로 확정하는 것. 어느 쪽이든 적법하도록 두 동의를 모두 받는다([정한 것](#정한-것))
- Google이 요청마다 받는 만 18세 확인 방식을 인정하는지: Gemini 약관 문제이고 개인정보 보호법과 별개다(이슈 #892)
- 가입 때 받는 개인정보 수집·이용 동의 문서 버전과 이용약관 버전을 올리는 것: [Gemini 생성기 정한 것](gemini-generator.md#정한-것)대로 올리지 않는다
- 엽서 요청을 거절할 때 화면에 버전 불일치를 따로 안내하는 것. 버전이 다르면 일반 오류로 보이고, 새로고침하면 새 고지가 나온다([가정](#가정))

## 작업 순서
1~3단계는 요청 API 필드를 함께 바꾸므로 한 PR에서 프론트엔드와 백엔드를 같이 배포한다. 백엔드 명령은 `backend/`에서, 프론트 명령은 `frontend/`에서 실행한다.

1. 요청 필드와 동의 기록 — #892-S3, #892-S4
   - 파일: `RequestPostcardRequest.java`(`consent`를 지우고 `thirdPartyConsent`·`overseasTransferConsent`·`consentVersion`, 세 불리언 모두 `JsonBooleanOnly`), `PostcardController.java`, `RequestPostcardCommand`, `RequestPostcardService.java`, `Postcard.java`(`requireConsent`와 동의 버전·시각), 새 `PostcardConsentPolicy`(버전 상수 1), `PostcardJpaEntity.java`(nullable `consent_version`, `consented_at`)
   - 테스트: `PostcardScenarioSupport.java`, `QuestionAnswerPostcardScenarioSupport.java`, `PostcardScenarioTest.java`(#103-S2, #797-S9 → #892-S3), `PostcardArchiveScenarioTest.java`, `PostcardPetDeletionScenarioTest.java`, `pet/PetProfilePhotoScenarioTest.java`
   - #892-S4는 `PostcardScenarioTest`의 #103-S1 정상 요청 테스트에 버전·시각 단언을 더하고, 옛 버전 거절은 #892-S3 테스트의 경우 목록에 더한다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.*' --tests 'com.pawmento.pet.PetProfilePhotoScenarioTest'`
2. 대기 엽서 차단 — #892-S5
   - 파일: `ProcessPostcardWorkService.java`(생성기 이름 검사 옆에서 동의 버전 비교, 같은 `finishFailed` 경로), `GeminiPostcardScenarioTest.java`
   - 엽서 행을 직접 넣어 대기 상태를 만드는 생성·이관 테스트(`PostcardWorkScenarioTest` 등)는 `consent_version`이 비면 이제 실패 처리되므로, 생성을 기대하는 행에는 현재 버전을 넣는다
   - 확인: `./gradlew test --tests 'com.pawmento.postcard.*'`
3. 동의 화면과 요청 본문 — #892-S1, #892-S2
   - 파일: 새 `frontend/features/legal/geminiTransfer.ts`(제공받는 자·이전받는 자, 연락처, 이전 국가 공통 상수), `frontend/features/postcard/utils/mailboxMemory.ts`(`postcardConsentNotice`를 두 고지로 나누고 공통 상수와 버전 상수 1을 씀), `frontend/features/postcard/api/postcardApi.ts`(`PostcardRequest`), `frontend/features/postcard/components/ServerMailboxScreen.tsx`(체크 상자 셋, 굵은 표시, 다시 만들기 때 모두 해제), `frontend/tests/postcard-api.test.ts`
   - #129-S4의 요청 테스트(`:119`)를 `#892-S1`로 바꿔 고지 항목과 일곱 조합을 확인한다. #129-S7 다시 만들기(`:388`)와 #129-S6(`:279`)의 요청 본문 기대값을 새 필드로 바꾼다
   - 확인: `node --experimental-strip-types --test tests/postcard-api.test.ts`
4. 처리방침과 약관 — #892-S6
   - 3단계와 같은 고지 문장을 쓰므로 3단계를 커밋한 뒤 시작한다
   - 파일: `frontend/features/legal/privacyPolicy.ts`(제4조, 제5조의2), `frontend/features/legal/serviceTerms.ts`(제9조의2), `frontend/features/legal/privacyConsent.ts`(Gemini 행의 구분), `docs/legal/privacy-consent.md`(수신처 표, 국외 이전 항목), `docs/legal/service-terms.md`(확인할 것 9를 이 이슈의 결정으로 닫음)
   - 제4조와 제5조의2의 표는 개인정보위 작성지침 양식의 표 머리를 따르고, 법인·연락처·이전 국가는 3단계의 공통 상수를 쓴다([참고](#참고))
   - 처리방침 `version`과 날짜는 [Gemini 생성기 작업 순서 3](gemini-generator.md#작업-순서)의 규칙을 따른다. 2026-12-10 이후 머지하면 `version` 2, 공고일은 머지일, 시행일은 공고일 7일 뒤다
   - 확인: #892-S6의 명령
5. 기존 계획 문서 고치기
   - 고칠 곳마다 `(고침 #892: …)`를 붙이고 기존 번호는 그대로 둔다
     - `docs/postcard/gemini-generator.md`: #797-S6 문구, #797-S8 국외 이전, #797-S9(→ #892-S3), [가정](gemini-generator.md#가정)의 국외 이전 항목과 "요청마다 받는 동의처럼 엽서에도 따로 저장하지 않는다"
     - `docs/postcard/generate.md:217`, `docs/postcard/question-answer-source.md:17`의 요청 예시
     - `docs/postcard/mailbox-screen.md`의 #129-S4(`:51-60`)와 #129-S7(`:91-100`)
     - `docs/deploy.md`의 AI 엽서 절: 이전 백엔드(#892 전)로 되돌릴 때는 새 동의 검사가 빠지므로 서버 `.env`의 `PAWMENTO_POSTCARD_GENERATOR`를 `fake`로 바꾼 뒤 되돌린다. 다시 #892 이후 백엔드를 배포한 뒤 [정한 것](#정한-것)의 실제 회원 자료 전송 조건을 확인하고 `gemini`로 돌린다
     - `docs/testing-coverage.md`의 postcard 절에 #797-S9와 #129-S4 테스트 이름이 #892 번호로 바뀐 것을 적는다
   - 확인: `git grep -n -E '"consent"|consent: true' -- docs/postcard frontend/features frontend/tests`에 새 필드 말고는 나오지 않는다. `git grep -n -E "제28조의8 제1항 제3호|계약 이행에 필요한" -- docs/postcard`에 `(고침 #892: …)` 표기와 이 계획의 [가정](#가정)·[참고](#참고) 말고는 나오지 않는다

## 정한 것
- 오용 감시가 제3자 제공인지 법률 자문으로 확정하지 않는다. 어느 쪽으로 판단되든 적법하도록 제3자 제공 동의와 국외 이전 별도 동의를 모두 받는다. 판단이 확정되지 않았다는 점은 [가정](#가정)에 남긴다. (2026-12-07 담당자 결정)
- 동의 기록은 엽서 행에 둔다. `postcards`에 nullable `consent_version`, `consented_at`을 더한다. 생성 작업이 같은 행에서 버전을 비교할 수 있고, nullable 칸을 더한 선례(`source_question`)가 있다. 가입 동의의 `member_consent`는 엽서와 이을 칸이 없어 쓰지 않는다. (2026-12-07 담당자 결정)
- 고지에 적을 제공받는 자·이전받는 자는 계약 법인과 처리 법인을 "등" 없이 하나씩 적는다: Google Cloud Korea LLC(계약), Google Asia Pacific Pte. Ltd., Google LLC. 연락처는 `googlekrsupport@google.com`이다. Google 계약 법인 안내와 처리자 DPA가 처리자를 계약 당사자인 Google 법인으로 정하고, 개인정보위 작성지침이 "등" 축약을 금하며, 개인정보위가 중계사만 적고 실제 수탁자를 뺀 처리방침에 시정명령을 내렸기 때문이다([참고](#참고)). 이슈가 적은 Google LLC만 적는 방식(당근·컴투스)은 계약 문서와 달라질 수 있어 쓰지 않는다. 담당자가 확인한 인보이스 발행 법인이 다르면 그 법인으로 바꾼다. 이 법인·국가는 공개 문서로 정한 값이라 확인 중이다. 실제 회원 자료를 보내기 전에 결제 프로젝트 기준으로 확정한다: Google Cloud 지원에 그 프로젝트의 Gemini API 처리 법인과 처리 국가를 문의하고, 답이 공개 문서와 다르면 고지를 고치고, 해당 Gemini 서비스의 수신 법인과 이전 국가를 뒷받침하는 근거를 받을 때까지 "확인 중"을 유지하고, 그동안 실제 회원 자료를 보내지 않는다. (2026-12-07 담당자 결정)
- 이전 국가는 "미국, 대만, 일본, 말레이시아, 싱가포르, 아일랜드, 네덜란드, 독일, 벨기에, 덴마크, 핀란드, 노르웨이, 영국, 칠레 및 그 밖에 Google 또는 그 대리인의 시설이 있는 나라"로 적고, 처리 지역을 Google이 정해 미리 특정할 수 없다는 설명과 Google 데이터센터 위치 링크를 붙인다. 작성지침의 "해당 국가를 모두 기재"에 맞춰 확인된 나라를 모두 적고, 약관이 정한 "Google 또는 그 대리인의 시설" 범위는 그대로 밝힌다. 데이터센터 목록이 바뀌어 나라가 달라지면 고지를 고치고 동의 버전을 올린다. 이 법인·국가는 공개 문서로 정한 값이라 확인 중이다. 실제 회원 자료를 보내기 전에 결제 프로젝트 기준으로 확정한다: Google Cloud 지원에 그 프로젝트의 Gemini API 처리 법인과 처리 국가를 문의하고, 답이 공개 문서와 다르면 고지를 고치고, 해당 Gemini 서비스의 수신 법인과 이전 국가를 뒷받침하는 근거를 받을 때까지 "확인 중"을 유지하고, 그동안 실제 회원 자료를 보내지 않는다. (2026-12-07 담당자 결정, PR #899 리뷰)
- 생성기는 Gemini API(AI Studio 키)를 그대로 쓴다. 처리 지역을 서울로 고정하려고 Vertex AI 지역 엔드포인트를 검토했지만, 쓸 수 있는 이미지 모델이 서울 리전에 없고 해외 지원 인력 접근도 남아 국외 이전 고지를 없앨 수 없다([참고](#참고)). (2026-12-07 담당자 결정)
- #892를 배포하기 전까지 개발 서버는 생성기 `gemini`로 가상 데이터(팀원이 만든 가상 회원·일기·사진)만 보낸다. 실제 회원 자료는 다음 세 가지가 끝난 뒤부터 보낸다: 새 처리방침 시행, 배포한 서버에서 동의 없는 요청이 외부로 나가지 않는 것(#892-S3·S5) 확인, 고지할 법인·국가 확정. 이전 백엔드로 되돌렸다가 `gemini`를 다시 켤 때도 같은 조건을 따른다. (2026-12-07 담당자 결정, PR #884·#899 리뷰. 고침 #892: PR #884 답글은 실제 사용자 자료가 갈 수 있다고 적었으나, 베타는 가상 데이터만 쓴다)
- 요청 API는 한 번에 바꾼다. `consent`를 지우고 `thirdPartyConsent`, `overseasTransferConsent`, `consentVersion`을 받는다. 이 API를 부르는 제품 코드는 같은 레포의 서버 우체통 하나라 프론트엔드와 백엔드를 같이 배포한다. 배포 순간 옛 화면에서 보낸 요청은 400을 받고, 새로고침하면 된다. (2026-12-07 담당자 결정)

## 가정
- 국외 이전 근거를 제28조의8 제1항 제1호(별도 동의)로 바꾼다. 처리방침 제5조의2에는 근거만 바꿔 계속 공개한다. 이전 [Gemini 생성기 가정](gemini-generator.md#가정)은 제3호 가목(계약 이행을 위한 처리위탁·보관)이었다. 위탁인지 제3자 제공인지는 여전히 확정하지 않았다.
- 제3자 제공 동의와 국외 이전 동의는 체크 상자를 따로 둔다. 제22조 제1항 후문의 "각각 동의" 목록에 제28조의8은 없지만, 제28조의8 제1항 제1호가 "별도의 동의"를 요구한다.
- 눈에 띄는 표시는 굵은 글씨로 한다. 고시 제4조는 글씨 크기·색·굵기·밑줄 중 하나로 명확히 표시하라고 하고, 9포인트·20% 같은 수치는 현행 고시에 없다.
- 보유·이용 기간은 오용 감시 기록 55일로 적는다. 그림 생성 요청은 `store: false`라 Interactions 저장을 하지 않는다. 유료 약관은 같은 기록을 "제한된 기간"이라고만 적어, 오용 감시 문서의 55일을 따른다.
- 이전받는 자의 연락처는 Google 한국어 개인정보처리방침의 문의 메일 `googlekrsupport@google.com`으로 적는다.
- 동의 버전은 백엔드 `PostcardConsentPolicy`와 프론트엔드 `mailboxMemory.ts`에 같은 상수로 둔다. 두 고지의 항목 중 하나라도 바뀌면 두 곳을 함께 올린다. 다르면 서버가 400 `VALIDATION`으로 거절한다.
- `consented_at`은 클라이언트 값을 받지 않고 서버가 요청을 받은 시각으로 둔다.
- 기존 엽서 행의 `consent_version`은 비워 둔다. 완료·실패한 엽서는 다시 보내지 않으므로 상관없고, 대기 중인 것만 #892-S5로 실패 처리된다.

## 참고
- 제17조 제2항: 제3자 제공 동의를 받을 때 제공받는 자, 그 이용 목적, 제공 항목, 보유·이용 기간, 거부할 권리와 거부의 불이익을 알린다. "다음 각 호의 어느 하나의 사항을 변경하는 경우에도 이를 알리고 동의를 받아야 한다."([제17조](https://www.law.go.kr/lsLawLinkInfo.do?lsJoLnkSeq=900078379&chrClsCd=010202))
- 제28조의8: 제1항 제1호는 "국외 이전에 관한 별도의 동의", 제2항은 미리 알릴 다섯 항목(항목, 나라·시기·방법, 이전받는 자의 명칭과 연락처, 이용목적과 보유·이용 기간, 거부 방법·절차·효과), 제3항은 그 사항이 바뀌면 알리고 동의를 받으라고 한다. 제4항은 국외 이전 때도 제17조부터 제19조까지를 지키라고 한다. 2027-03-09 시행 개정(법률 제21910호)은 제1항부터 제3항을 바꾸지 않는다([제28조의8](https://www.law.go.kr/LSW/lsLinkCommonInfo.do?lsJoLnkSeq=1033215319), 시행 2026-09-11 기준)
- 제22조 제1항과 시행령 제17조: 동의 사항을 구분해 알린다. 중요한 내용은 제공받는 자와 그 이용 목적, 보유·이용 기간 등이고(시행령 제17조 제3항), 동의 여부를 선택할 수 있다는 사실을 명확히 표시한다(제4항). 표시 방법은 글씨 크기·색깔·굵기·밑줄 등이다([개인정보 처리 방법에 관한 고시](https://www.law.go.kr/admRulLsInfoP.do?admRulSeq=2100000257596) 제4조, 2025-04-11 시행). "알기 쉬운 개인정보 처리 동의 안내서"(9포인트·20%)는 2025-07에 폐지됐다([개인정보위](https://www.pipc.go.kr/np/cop/bbs/selectBoardArticle.do?bbsId=BS074&mCode=C020010000&nttId=11349))
- 계약 법인: Gemini API는 활성 결제 계정이 연결된 Cloud 프로젝트로 부를 때 유료 등급이고, 유료 등급의 "Google"은 [Google 계약 법인 안내](https://cloud.google.com/terms/google-entity)를 따른다([추가 약관](https://aistudio.google.com/docs/terms)). 청구지가 한국이면 계약 법인은 Google Cloud Korea LLC(서울 강남구 테헤란로 152)이고, 재판매인이 맺은 계약에서 "Google"은 Google Asia Pacific Pte. Ltd.와 그 계열사다. 미국 등 표에 없는 지역만 Google LLC다(2026-11-24 수정본). Google APIs 약관의 Google LLC는 추가 약관이 달리 정하지 않을 때만 쓰인다([Google APIs Terms](https://developers.google.com/terms))
- 처리방침 양식: 개인정보위 「2026 개인정보 처리방침 작성지침」(2026-04 개정)은 제3자 제공 표 머리를 "제공받는 자 | 제공 목적 | 제공 항목 | 보유 및 이용기간"으로, 국외 이전 표 머리를 "관련 근거, 이전하는 개인정보 항목, 이전 국가, 이전 시기 및 방법, 이전받는 자, 개인정보 이용 목적, 보유 및 이용 기간"으로 예시한다. 제공받는 자는 "'~등' 또는 'A업체 등 O개사'와 같이 축약하여 기재하여서는 아니 되며" 명칭을 명확히 적는다. 이전받는 자는 법인이면 명칭과 연락처를 적고, 클라우드로 여러 나라에 이전되면 그 나라를 모두 적는다. 재판매인이나 국내 계열사를 거친 계약에서 누구를 적을지는 정하지 않는다([작성지침](https://www.pipc.go.kr/np/cop/bbs/selectBoardArticle.do?bbsId=BS217&mCode=D010030000&nttId=12018))
- 실제 처리자 공개: 개인정보위는 처리방침에 "한국 이용자의 개인정보를 처리하는 자가 누구인지 명확히" 적으라고 설명했다([2025-01 설명](https://www.pipc.go.kr/np/cop/bbs/selectBoardArticle.do?bbsId=BS292&mCode=I040010000&nttId=10951)). 애플이 중계사(NHN KCP)만 적고 실제 국외 수탁자(알리페이)를 빼자 공개하도록 시정명령했다([보도](https://www.pipc.go.kr/np/cop/bbs/selectBoardArticle.do?bbsId=BS074&mCode=C020010000&nttId=10955))
- Google 처리자 DPA: "Google"은 "the Google Entity that is party to the Agreement"이고, Google Entity는 "Google LLC, Google Ireland Limited or any other Affiliate of Google LLC"다. "Google may process Partner Personal Data in any country in which Google or its Subprocessors maintain facilities."(Version 10, 2026-05-07, [DPA](https://business.safety.google/processorterms/)). Google Cloud PIPA 백서는 국외 이전 고지를 고객 책임으로 두고 DPA의 정보로 고지하라고만 하며, 고지 문구 예시는 없다([백서](https://services.google.com/fh/files/misc/korea_personal_information_protection_act_googlecloud_whitepaper.pdf) 14쪽)
- 공개 사례(2026-12-07 조회): 당근과 컴투스(Hive)는 처리위탁 근거로 "Google LLC", `googlekrsupport@google.com`, 미국을 적는다([당근](https://privacy-policy.daangn.com/daangn_business/business_abroad_processor/), [Hive](https://terms.withhive.com/terms/policy/view/M308/T3)). 로피드 법률사무소는 유료 Gemini API에 "Google Cloud Korea LLC"와 "Google Asia Pacific Pte. Ltd."를 주소와 함께 적고, 위치를 "Google 또는 그 대리인이 처리 시설을 운영하는 국가"로 적는다([로피드](https://www.lawpid.kr/privacy))
- 법인별 역할: 처리자 DPA가 가리키는 재위탁 목록(`business.safety.google/subprocessors`, 2025-12-12 갱신)에는 Gemini API 행이 없다. 계약 법인 안내는 Google Cloud Korea LLC를 "authorized reseller"로만 적고, 데이터를 직접 처리하는지는 적지 않는다. 세 법인이 Gemini API 자료를 각각 어느 나라에서 무슨 처리로 다루는지는 공개되지 않는다. Google Cloud 재위탁 표(`cloud.google.com/terms/subprocessors`)의 세 법인 행(싱가포르, 한국, 미국)은 "All Google Cloud Platform Services"용이고 Gemini API 약관이 끌어오지 않는다(2026-12-07 조회)
- 처리 지역: AI Studio 키로 부르는 Gemini API에는 처리 지역을 고르는 기능이 없다. 약관은 "This data may be stored transiently or cached in any country in which Google or its agents maintain facilities."라고 적는다([추가 약관](https://aistudio.google.com/docs/terms)). Google 데이터센터 위치 FAQ에서 운영 중인 거점이 있는 나라는 미국, 대만, 일본, 말레이시아, 싱가포르, 아일랜드, 네덜란드, 독일, 벨기에, 덴마크, 핀란드, 노르웨이, 영국, 칠레 14개이고, 인도·태국·스웨덴·오스트리아·우루과이는 짓는 중이다. 위치 색인은 "11 active countries"라고만 적어 숫자가 맞지 않는다([위치](https://datacenters.google/locations/), [FAQ](https://datacenters.google/discover-more/faq/), 2026-12-07 조회). 아이엠미리는 같은 이유로 이전 국가를 "미국 및 기타 Google Cloud 처리 지역"으로 적었다([처리방침](https://miri.im/privacy-en))
- Vertex AI 서울 리전: `gemini-nano-banana-2.1`·`gemini-3-pro-image`는 `global`만, `gemini-3.1-flash-image`는 `global`과 미국·EU 멀티 리전만 제공되고 서울·도쿄 등 아시아 단일 리전에는 없다. `global` 요청은 "may be processed in any Google Cloud location around the world, and therefore don't provide any data residency guarantees"다. 서울 리전이어도 기술 지원은 전 세계 인력이 돌아가며 맡는다("follow-the-sun"). Vertex 약관에도 만 18세 미만 서비스 사용 제한이 있다([제공 리전](https://docs.cloud.google.com/gemini-enterprise-agent-platform/resources/locations), [데이터 거주](https://docs.cloud.google.com/gemini-enterprise-agent-platform/resources/data-residency), [재위탁 FAQ](https://cloud.google.com/terms/subprocessors), [서비스별 약관](https://cloud.google.com/terms/service-terms) 20.d, 2026-12-05 갱신 기준)
- 연락처: Google 한국어 개인정보처리방침의 문의 메일은 `googlekrsupport@google.com`이다. 국내대리인은 구글코리아 유한회사(`data-access-requests@google.com`)다([개인정보처리방침](https://policies.google.com/privacy?hl=ko), [한국 거주자 추가 정보](https://policies.google.com/privacy/additional?hl=ko))
- 오용 감시: 프롬프트, 함께 보낸 내용, 결과를 55일 보관한다. 안전 필터에 걸린 내용은 권한을 받은 Google 직원이 볼 수 있고, 정책 집행용 모델 말고는 학습에 쓰지 않는다([오용 감시](https://aistudio.google.com/docs/usage-policies), 2026-12-07 조회)
- 위탁과 제3자 제공은 누구의 업무·이익을 위한 처리인지로 가린다(대법원 2017. 4. 7. 선고 2016도13263). 개인정보위 생성형 AI 안내서(2025-08, 19~20쪽)는 기업용 API와 DPA로 맡긴 사례를 처리위탁으로 들고, 오용 감시는 다루지 않는다([안내서](https://pipc.go.kr/np/cop/bbs/selectBoardArticle.do?bbsId=BS074&mCode=C020010000&nttId=11410))
- 계획을 세울 때의 코드: 요청 동의 검증은 `RequestPostcardRequest.java:8-23`(`@NotNull`·`@AssertTrue`), `Postcard.requireConsent`(`Postcard.java:111-161`)에 있고 횟수 차감·저장보다 먼저 거절한다. 엽서 행에는 동의 값을 저장하지 않는다. 생성기 이름이 다른 대기 엽서를 실패 처리하는 곳은 `ProcessPostcardWorkService.java:23-51`, 횟수 반환은 `PostcardWorkTransactions.java:25-39`다. 스키마는 Hibernate `ddl-auto: update`와 `db/postcard-schema.sql`로 바뀐다
