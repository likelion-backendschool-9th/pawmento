# 우체통 엽서 화면을 API에 연결

관련 이슈: [#129](https://github.com/likelion-backendschool-9th/pawmento/issues/129) · 서버 계약: [정원 우체통 AI 엽서 생성](generate.md)(#103)

## 한눈에
- 끝나면: 로그인한(HTTP 세션) 보호자가 정원 모드 아이의 우체통에서 베타 안내와 오늘 남은 횟수를 본다. 기억 뽑기로 본인이 쓴 다이어리와 질문 답변 중 하나를 무작위로 고르고, 외부 전송에 동의해 엽서를 요청한다. 만드는 중 상태를 거쳐 완성되거나 실패한 엽서를 본다. 보관함에서 엽서를 열어 보고, 내려받고, 지운다. 데모 세션의 우체통은 지금처럼 브라우저에 저장하는 데모로 남는다.
- 이번 범위: 프론트엔드만 바꾼다. 서버는 #103 API에 더해, 다이어리 목록의 작성자 거르기와 엽서 요청의 작성자 확인(#526), 질문 답변 원본(#125)이 필요하다.
- 결정 필요: 없음
- 규모: 5단계. 3단계는 #526과 #125의 서버 구현이 develop에 머지된 뒤 머지한다

## 1. 우체통 진입과 남은 횟수 (#129-R1)
HTTP 세션에서 정원 모드 아이의 소유자가 우체통 주소를 열면 서버 우체통 화면이 보이고, `GET /postcards/usage`로 받은 베타 표시와 오늘 남은 횟수가 나온다. 소유자가 아니거나 정원 모드가 아니면 엽서 API를 부르지 않고 안내만 보인다.

#129-S1 정상 [테스트]
- Given 서버 세션이고 아이 콩이(petId 10)가 `GARDEN` 모드이며 `accessRole`이 `OWNER`다
- Given `GET /api/v1/postcards/usage?petId=10`이 `{"beta": true, "dailyLimit": 3, "usedToday": 1, "remainingToday": 2}`를 돌려준다
- When  보호자가 `/pets/10/garden/mailbox`를 연다
- Then  준비 중 안내 대신 서버 우체통 화면이 보인다
- Then  보관함에 베타 표시와 "오늘 내 남은 횟수 2장"이 보인다
- Then  남은 횟수 옆에 "서비스 전체 한도가 차면 남은 횟수가 있어도 만들 수 없어요"가 보인다
- When  usage가 `beta: false`를 돌려준다
- Then  베타 표시가 보이지 않는다
- When  보호자가 `/pets/10/garden/postcards/new`를 연다
- Then  작성 화면이 열린다. 하단 우체통 메뉴의 `/pets/10/garden/mailbox/new`에서도 같은 화면이 열린다. "편지 열기" 옆에 베타 표시와 "오늘 남은 횟수 2 / 3"이 보이고, 그 아래에 서비스 전체 한도 안내가 보인다. (고침 #966: 첫 진입을 작성 화면으로 바꾸고 남은 횟수와 회원 한도를 함께 표시)

#129-S2 우체통을 쓸 수 없는 아이 [테스트]
- Given 콩이의 `accessRole`이 `FAMILY`다
- When  `/pets/10/garden/mailbox`를 연다
- Then  엽서는 아이의 보호자만 만들 수 있다는 안내가 보이고, 엽서 API는 불리지 않는다
- Given 콩이가 `ACTIVE` 모드이고 `accessRole`이 `OWNER`다
- Then  "우체통은 정원에서 이용해요" 안내가 보이고, 엽서 API는 불리지 않는다

## 2. 기억 뽑기 (#129-R2)
기억 뽑기는 보호자 본인이 그 아이에 대해 쓴 다이어리와 질문 답변을 한 후보로 묶어 하나를 무작위로 보여 준다. 다른 가족이 쓴 기록은 후보에 넣지 않는다. 고른 것의 종류에 따라 `source.kind`를 `DIARY` 또는 `QUESTION_ANSWER`로 보낸다. 다시 뽑아도 횟수를 쓰지 않는다.

#129-S3 정상 [테스트]
- Given 보호자 A(`GET /members/me`의 `id` 1)가 쓴 콩이 다이어리가 23개, 질문 답변이 7개이고, 다른 가족이 쓴 다이어리와 답변도 있다
- When  A가 기억 뽑기를 누른다
- Then  `GET /api/v1/diaries?petId=10&authorMemberId=1&page=0&size=1`과 `GET /api/v1/questions/answers?petId=10&authorMemberId=1&page=0&size=1`로 `totalElements` 23과 7을 받는다
- Then  0~29 중 무작위 수 하나를 골라, 0~22면 그 수를 `page`로 다이어리를, 23~29면 (수 − 23)을 `page`로 질문 답변을 같은 조건으로 다시 불러 보여 준다
- Then  질문 답변이면 질문 원문과 답변 글을 함께 보여 준다. 글과 사진을 확인한 뒤 요청에 동의할 수 있고, 다시 뽑으면 동의 상자가 해제된다. (고침 #966: 선택한 기록을 먼저 확인하고 동의)
- Then  다른 가족이 쓴 기록은 뽑히지 않고, 엽서 API는 불리지 않는다
- Given A가 쓴 다이어리는 0개, 질문 답변은 7개다
- Then  질문 답변 중에서만 뽑는다
- Given A가 쓴 다이어리와 질문 답변이 모두 0개다(다른 가족의 기록은 있다)
- Then  내가 쓴 기록이 없다는 안내와 다이어리·질문으로 가는 길이 보인다

## 3. 동의하고 요청, 결과까지 (#129-R3)
보호자가 외부 전송 안내에 동의해 요청하면 만드는 중 상태를 거쳐 완성되거나 실패한 엽서가 보인다.

#129-S4 정상 [테스트]
- Given 뽑은 일기의 `diaryId`가 7이다
- Then  제3자 제공과 국외 이전 고지에 다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류를 보낸다고 적혀 있다. 품종은 적혀 있지 않다 (고침 #512: 엽서 재료에서 품종 제외) (고침 #797: Google 전송 안내와 만 18세 이상 확인) (고침 #797: 반려동물 종류로 표기 통일)
- When  보호자가 제3자 제공 동의, 국외 이전 동의, 만 18세 이상 확인 중 하나라도 체크하지 않는다.
- Then  요청 버튼이 눌리지 않는다
- When  세 항목을 모두 체크하고 요청 버튼을 빠르게 두 번 누른다.
- Then  `POST /api/v1/postcards?petId=10`에 `{"source":{"kind":"DIARY","id":7},"thirdPartyConsent":true,"overseasTransferConsent":true,"adultConfirmed":true,"consentVersion":1}`이 쿠키와 함께 한 번만 간다.
- Given 뽑은 것이 A의 질문 답변 5번이다
- When  세 항목을 모두 체크하고 요청한다.
- Then  `{"source":{"kind":"QUESTION_ANSWER","id":5},"thirdPartyConsent":true,"overseasTransferConsent":true,"adultConfirmed":true,"consentVersion":1}`이 간다. (고침 #892: 고지·요청 테스트는 #892-S1이 되고, 상세 조회 테스트는 #129-S4를 유지한다)
- Then  202의 `postcardId` 1로 편지를 열어 엽서 상세에 가고 "기억을 엽서에 담는 중" 상태를 본다. (고침 #966: 봉투 열기 연출과 도착한 엽서 화면)
- When  상세가 `PROCESSING`인 동안 3초마다 `GET /api/v1/postcards/1?petId=10`을 다시 부르고, 응답이 `COMPLETED`가 된다
- Then  다시 부르기를 멈추고 `title`·`text`와 그림을 보여 준다
- Then  그림은 응답의 `imageUrl` 주소를 쿠키를 포함해 그대로 불러 받는다
- Then  `COMPLETED`를 받은 뒤 늦게 도착한 `PROCESSING` 응답은 화면을 바꾸지 않는다
- Then  화면의 배지·그림 설명에 "데모 엽서", "원본 사진" 같은 데모 문구가 없다

만 18세 이상 확인 체크와 안내 문구는 #797-S10에서 직접 확인한다.

#129-S5 실패: 만드는 중 실패 [테스트]
- Given 상세를 다시 부르던 중 응답이 `status: "FAILED"`, `errorMessage: "엽서를 만들지 못했어요. 다시 요청해 주세요."`가 된다
- Then  다시 부르기를 멈추고 그 문구와 "다시 만들기"를 보여 준다
- Then  편지를 열어 들어간 상세에서도 남은 횟수를 다시 부른다(실패하면 회원당 횟수가 돌아온다). (고침 #966: 도착한 엽서 화면에서도 갱신)
- Given 상세 다시 부르기가 네트워크 오류로 실패한다
- Then  다시 부르기를 멈추고 다시 불러오기 버튼을 보여 준다

## 4. 재료 부족 보완 (#129-R4)
뽑은 다이어리에 글도 쓸 수 있는 사진도 없으면, 보호자가 다시 고르거나 설명 한 줄을 더해 요청한다.

#129-S6 실패: 재료 부족 [테스트]
- Given 서버가 요청에 409와 `message: "그림으로 만들 내용이 부족해요. 다른 기록을 고르거나 설명을 더해 주세요."`를 돌려준다
- When  보호자가 요청한다
- Then  그 문구 옆에 "다시 고르기", "설명 더하기"가 보인다. "다시 고르기"로 뽑은 기록에는 새로 동의한다. (고침 #966: 다시 고른 기록을 확인하고 동의)
- When  "설명 더하기"에 "공원 벤치 옆에서 낙엽을 밟으며 놀았다"를 쓰고 다시 요청한다
- Then  같은 일기 ID와 `note`가 담긴 요청이 간다
- Then  설명 입력은 200자를 넘겨 보낼 수 없고, 공백만 쓴 설명으로는 요청 버튼이 눌리지 않는다

## 5. 제한과 실패 안내 (#129-R5)
하루 제한이면 서버가 준 안내를 보고, 실패한 엽서는 같은 원본으로 새로 요청할 수 있다.

#129-S7 실패: 하루 제한과 다시 만들기 [테스트]
- Given 서버가 요청에 409와 `message: "엽서는 베타 기간에 하루 3장까지 만들 수 있어요."`를 돌려준다
- Then  그 문구가 보이고, 남은 횟수를 다시 불러 "오늘 남은 횟수 0 / 3"과 오늘 한도를 다 썼다는 안내를 보인다. (고침 #966: 회원 한도와 사용 불가 이유를 함께 표시)
- Given usage가 `remainingToday: 2`인데 서버가 요청에 409와 `message: "오늘은 엽서를 더 만들 수 없어요. 내일 다시 시도해 주세요."`(서비스 전체 한도, #103-S3)를 돌려준다
- Then  그 문구가 보이고, 남은 횟수가 2장이어도 지금 만들 수 있다는 안내는 보이지 않는다
- Given 엽서 1의 상세가 `FAILED`이고 `source: {"kind":"DIARY","id":7}`, `note: "낙엽"`이다
- When  보호자가 "다시 만들기"를 누른다
- Then  `POST`는 가지 않는다. 일기 7을 다시 불러 지금의 글·사진과 설명 "낙엽"이 채워진 작성 화면을 보여 준다. 제3자 제공 동의, 국외 이전 동의, 만 18세 이상 확인은 모두 해제돼 있다. (고침 #797: 다시 만들 때 전송 동의와 만 18세 이상 재확인)
- When  보호자가 내용을 확인한 뒤 세 항목을 모두 체크하고 요청한다.
- Then  새 `POST`에 `{"source":{"kind":"DIARY","id":7},"note":"낙엽","thirdPartyConsent":true,"overseasTransferConsent":true,"adultConfirmed":true,"consentVersion":1}`이 담긴다. 새 `postcardId`의 상세로 간다. (고침 #892: 다시 만들 때 세 항목을 다시 확인하고 동의 버전도 보낸다)
- Given 실패한 엽서의 원본이 `{"kind":"QUESTION_ANSWER","id":5}`다
- When  "다시 만들기"를 누른다
- Then  답변 5번을 다시 불러 같은 방식으로 작성 화면을 채운다
- Given 원본 기록이 지워졌다
- When  "다시 만들기"를 누른다
- Then  원본을 불러오다 404를 받아 원본 기록이 없다는 안내와 기억 뽑기로 가는 길이 보이고, `POST`는 가지 않는다
- Then  서버 오류는 데모 엽서나 빈 목록으로 바꾸지 않고 오류 안내로 보인다

## 6. 보관함 (#129-R6)
보호자는 아이의 엽서를 최신순으로 보고, 열어 보고, 내려받고, 지운다.

#129-S8 정상 [테스트]
- Given `GET /api/v1/postcards?petId=10&size=20`이 엽서 20장과 `nextCursor: 5`를 돌려준다
- When  보호자가 보관함을 열고 "더 보기"를 누른다
- Then  `cursor=5`로 다음 장들을 받아 이어 붙이고, `nextCursor: null`이면 "더 보기"가 사라진다
- When  보호자가 엽서 1을 열고 지우기를 확인한다
- Then  `DELETE /api/v1/postcards/1?petId=10`이 가고, 204를 받으면 보관함으로 돌아가 엽서 1이 목록에 없다
- When  지우기 확인을 취소한다
- Then  `DELETE`가 가지 않는다

#129-S9 내려받기 [직접]
- Given 개발 서버에서 완성된 엽서 하나가 있다
- When  보호자가 상세의 "엽서 저장하기"를 누른다
- Then  앞면에 서버 그림, 뒷면에 제목과 문구가 있는 파일이 저장되고, 네트워크와 로그인 없이 열어도 그림이 보인다
- Then  화면과 파일에는 같은 원본 기록 날짜가 나오고, 원본 날짜를 읽을 수 없으면 엽서 날짜가 나온다. "이미지 다운로드"를 누르면 그림 파일만 저장된다. (고침 #966: 양면 HTML과 그림을 따로 저장하고 날짜를 통일)
- Then  파일에 "실시간 AI 생성 아님", "이전 방식의 사진 엽서" 같은 데모 문구가 없다
- Then  넓은 화면과 인쇄에서 그림이 앞면 그림 영역 안에 있고, 문구가 뒷면 한 쪽에 들어가면 A5 가로 인쇄가 앞뒤 2쪽으로 나온다 (고침 #574: 그림이 앞면을 넘어 제목을 덮고 인쇄가 3쪽으로 나왔다)

## 범위 밖
- 서버 작업. 다이어리 목록의 `authorMemberId` 거르기와, 엽서 요청에서 다른 가족이 쓴 다이어리를 거절하는 일은 #526(다시 열기)에서 한다. `QUESTION_ANSWER` 원본과 그 작성자 확인은 #125에서 한다. 산책 원본은 #126
- 엽서 그림 재료에서 품종 빼기: #512에서 했다. 동의 안내에도 품종을 쓰지 않는다
- 탈퇴 회원의 엽서 삭제: #511(PR #518). 화면은 서버가 돌려준 목록을 그대로 보여 준다
- 서버 다시 시도 API와 실패 이유별 안내: #128. 이번에는 실패한 엽서의 원본·설명을 채운 작성 화면에서 새로 동의받아 요청만 한다
- 보관함 즐겨찾기(데모의 `saved` 탭): 서버에 없다(#103 범위 밖). HTTP 화면에서는 탭을 보이지 않는다
- 데모 세션의 우체통: 지금 동작 그대로 둔다
- 우체통 디자인 개편: #233. 이번에는 기존 `MailboxScreen`·`PostcardPaper`의 배치를 다시 쓰되, 배지·그림 설명·내려받기 파일의 데모 문구는 서버 화면에서 쓰지 않는다

## 작업 순서
1. 엽서 API 클라이언트와 HTTP 우체통 진입 — S1, S2
   - 파일: 새 `frontend/features/postcard/api/postcardApi.ts`(`createPostcardApi(http)`: usage·list·get·request·remove. 응답은 서버 모양 그대로 `postcardId`·`source`·`note`·`errorMessage`·`imageUrl`을 담은 서버 엽서 타입으로 돌려주고, 데모 `Postcard` 타입으로 바꾸지 않는다), 새 `frontend/features/postcard/components/ServerMailboxScreen.tsx`, `frontend/features/shell/components/AuthenticatedLayout.tsx`(HTTP 세션에서 `/pets/{id}/garden/mailbox` 이하와 `/pets/{id}/garden/postcards/new`를 서버 우체통으로), `frontend/app/composition.ts`, 새 `frontend/tests/postcard-api.test.ts`
   - 확인: `cd frontend && npm run lint && npx tsc --noEmit && node --experimental-strip-types --test tests/postcard-api.test.ts`
2. 보관함 목록·상세 보기·삭제 — S8
   - 파일: `frontend/features/postcard/components/ServerMailboxScreen.tsx`(보관함, 완성·실패 상세 보기), 그림은 `imageUrl`을 쿠키 포함 `fetch`로 받는다(`createApiClient`의 get은 `/api/v1`을 붙이고 JSON으로 읽어 쓰지 않는다), `frontend/tests/postcard-api.test.ts`
   - 확인: 1단계와 같은 명령
3. 기억 뽑기(본인 다이어리·질문 답변)와 요청, 만드는 중 다시 부르기, 완성·실패 — S3, S4, S5
   - 파일: `frontend/features/postcard/components/ServerMailboxScreen.tsx`(작성), 본인 ID는 `createMemberApi`의 `GET /members/me`, `createDiaryReadApi(http).list`에 `authorMemberId` 추가, 질문 답변 목록은 `frontend/features/postcard/api/postcardApi.ts`에서 `GET /questions/answers`를 부른다(질문 화면 HTTP 클라이언트 #514는 아직 없다), `frontend/tests/postcard-api.test.ts`
   - 의존: #526(다이어리 목록 작성자 거르기, 요청 작성자 확인)과 #125 작업 순서 1(`QUESTION_ANSWER` 요청과 작성자 확인)이 develop에 머지된 뒤 머지한다. 그 전에는 다이어리 목록이 `authorMemberId`를 무시해 가족 기록이 뽑히고, 질문 답변 요청은 400이 된다. 구현과 테스트는 응답을 흉내 내 먼저 할 수 있다
   - 확인: 1단계와 같은 명령
4. 재료 부족·제한 안내와 다시 만들기 — S6, S7
   - 파일: `frontend/features/postcard/components/ServerMailboxScreen.tsx`, `frontend/tests/postcard-api.test.ts`
   - 확인: 1단계와 같은 명령
5. 내려받기 — S9
   - 파일: `frontend/features/postcard/utils/downloadPostcard.ts`(서버 그림을 받아 파일 안에 넣고 데모 문구를 쓰지 않는 분기), `frontend/features/postcard/components/ServerMailboxScreen.tsx`
   - 확인: 1단계와 같은 명령, 개발 서버에서 S9

## 정한 것
- 엽서는 본인이 쓴 다이어리와 질문 답변 중 하나를 무작위로 골라 만든다. 개인정보 때문에 다른 가족이 쓴 기록은 재료로 쓰지 않는다. (2026-12-03 담당자 결정. 고침 #129: '일기만 뽑기'에서 바꿈)
- 탈퇴 회원이 만든 엽서는 서버가 지운다(#511). 재료가 본인 기록뿐이므로 다른 회원의 엽서에 탈퇴 회원의 기록이 남지 않는다.
- 본인 기록 제한은 화면만으로 지키지 않는다. 서버가 엽서 요청에서 다른 가족의 기록을 거절한다(#526, #125).
- 동의 안내 문구에 전송 대상인 외부 AI 서비스(Google Gemini API)를 적는다. 안내에는 일기 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류가 보내진다는 점을 적는다. 품종은 엽서 재료로 쓰지 않으므로 적지 않는다([#103 정한 것](generate.md#정한-것)). (고침 #512: 엽서 재료에서 품종 제외) (고침 #797: 전송 대상이 Google로 변경) (고침 #797: 반려동물 종류로 표기 통일)
- "다시 만들기"는 바로 요청하지 않고, 실패한 엽서의 원본과 설명을 채운 작성 화면으로 가서 새로 동의받는다. 서버는 요청할 때마다 원본의 글과 사진을 다시 읽으므로, 첫 요청 뒤 고친 내용이 보내질 수 있다. (PR #520 리뷰 반영) (고침 #892: 다시 만들 때도 두 동의와 연령 확인이 필요하다.) [서버의 원본 조회](../../backend/src/main/java/com/pawmento/postcard/application/service/RequestPostcardService.java#L39)
- 남은 횟수는 회원별 한도만 반영하고 서비스 전체 한도(`dailyLimitTotal`, `PostcardLimitProperties.java`)는 `usage`에 없다. 그래서 남은 횟수를 "만들 수 있다"는 약속으로 쓰지 않고, 전체 한도에 걸린 409는 서버 `message`를 그대로 보여 준다. (PR #520 리뷰 반영)
- 기억 뽑기는 #103에서 정한 `size=1`과 무작위 `page` 방식을 본인 다이어리 목록과 본인 질문 답변 목록에 함께 쓴다. 요청의 `source.id`에는 다이어리면 `diaryId`, 질문 답변이면 `answerId`를 넣는다([#103 정한 것](generate.md#정한-것)). (고침 #129: 질문 답변 추가, 본인 기록으로 거르기)

## 가정
- 무작위 뽑기는 종류별 반반이 아니라 기록 하나하나를 같은 확률로 고른다. 두 목록의 `totalElements`를 더한 범위에서 하나를 고른다.
- 질문 답변은 답한 때의 모드와 상관없이 모두 후보다. 목록 API의 `mode` 거르기를 쓰지 않는다.
- 다이어리 목록의 작성자 거르기는 질문 답변 목록과 같은 이름 `authorMemberId`로 서버에 더한다고 본다(#526에서 확정).
- 엽서는 소유자만 만들 수 있다(#103). 가족(`accessRole: FAMILY`)에게는 엽서 API를 부르지 않고 안내만 보여 준다. 서버가 403을 내는 요청을 미리 막는다.
- 만드는 중 다시 부르기는 3초 간격으로 하고, `COMPLETED`·`FAILED`·조회 실패에서 멈추며, 상세 화면을 떠나도 멈춘다. 생성은 보통 1분 안에 끝나고, 서버는 10분이 지나면 실패로 돌린다(#797-S11, #103-S13). (고침 #797: 실제 확인 시나리오 변경)
- 하루 제한, 재료 부족, 실패 안내 문구는 서버 `message`·`errorMessage`를 그대로 보여 준다. 화면에 횟수나 문구를 고정하지 않아 설정이 바뀌어도 맞는다.
- 남은 횟수는 회원 기준이라 아이 이름을 붙이지 않는다. 작성 화면에는 남은 횟수와 회원 한도를 함께 표시한다. 화면을 열 때, 요청 뒤(성공·409 모두), 엽서가 `FAILED`가 됐을 때 다시 부른다. (고침 #966: 작성 화면의 횟수 비율 표시)
- 내려받기는 지금 데모처럼 양면 HTML 파일로 만든다. 서버 그림은 쿠키가 있어야 열려서, 받은 그림을 data URL로 파일 안에 넣는다.
- 보관함에서는 상태와 상관없이 엽서를 지울 수 있다. 서버 삭제가 상태와 상관없이 204다(#103-S6, #103-S8).

## 참고
- 서버 계약은 [#103 API](generate.md#api)다. 하루 제한·재료 부족·정원 아님은 모두 409 `CONFLICT`이고, 429는 없다. 이미지는 서명 URL이 아니라 `GET /api/v1/postcards/{postcardId}/image?petId=`가 바이트로 준다(`Cache-Control: private, no-store`). 응답의 `imageUrl`이 이미 이 전체 경로다(`PostcardResponse.java:54-55`).
- 서버 응답과 데모 모델은 다르다. 서버는 `postcardId`(숫자), `source`(객체 하나), `note`, `errorMessage`(없으면 `null`), `imageUrl`(완성 전 `null`)이다(`PostcardResponse.java:7-18`). 데모는 `id`(문자열), `sourceEntries`(배열), `error`(`""`), `imageUrl`(`""`)과 `saved`·`ownerId`를 쓰고 `note`가 없다(`frontend/features/postcard/types/Postcard.ts:1-18`).
- 데모 화면은 완성 배지를 "데모 엽서"로 쓰고(`MailboxScreen.tsx:123-128`), 데모 그림이 없으면 원본 사진으로 그리며(`PostcardPaper.tsx:87-99`), 내려받은 파일 하단에 데모 문구를 넣는다(`downloadPostcard.ts:71`).
- 공통 HTTP 클라이언트 `createApiClient`는 경로 앞에 `/api/v1`을 붙이고 쿠키를 보내며(`frontend/lib/http/apiClient.ts:35-51`), 본문을 JSON으로 읽고 실패하면 `{code, message}`를 `ApiError`로 던진다. 다이어리 읽기(#366)가 같은 방식으로 HTTP 화면을 연결했고, 실패를 데모 데이터로 바꾸지 않는다([다이어리 읽기 화면](../diary/frontend-read.md)).
- HTTP 세션의 `AuthenticatedLayout`은 허용 경로를 페이지로 그리고, 일기 작성·조회와 홈을 서버 화면으로 그린 뒤, 나머지 주소는 "기록 화면을 연결하고 있어요"로 대신 그린다(`AuthenticatedLayout.tsx:81-83`, `httpEntryRoute.ts:3-8`).
- 하단 메뉴는 `/garden/mailbox`와 `/garden/postcards`를 모두 우체통으로 친다(`frontend/features/shell/utils/navigation.ts:18`). `/garden/postcards/new`는 데모 우체통 작성 화면을 그린다.
- 데모의 반려동물 입력은 이름, 종류, 생일, 사진만 받고 품종 입력이 없다(`frontend/features/pet/components/PetIntroductionFields.tsx:53`의 종류 선택). 서버에 품종이 남아 있어도 엽서 생성에는 쓰지 않는다(#512).
- 서버 아이 정보(`ServerPet`)에 `mode`와 `accessRole`(`OWNER`·`FAMILY`)이 있다(`frontend/features/pet/types/ServerPet.ts`).
- 서버 남은 횟수는 회원별이고 모드를 보지 않는다. 생성만 정원이 아니면 409다(`GetPostcardUsageService.java:23-27`, `Postcard.java:130`).
- 다이어리 목록은 작성자와 상관없이 그 아이의 가족 다이어리를 모두 돌려주고, 작성자로 거르는 조건이 없다(`DiaryController.java:62-77`의 `petId`·`date`·`from`·`to`·`page`·`size`). 항목에는 `author.memberId`가 있다(`DiaryEntryResponse.java:10`, `19`).
- 질문 답변 목록 `GET /questions/answers?petId=&authorMemberId=&page=&size=`가 develop에 있고(`QuestionController.java:79-93`, `QuestionAnswerQuery.java:53`), 응답은 `items`·`totalElements`이며 항목에 `answerId`·`question`·`content`·`attachments`가 있다(`QuestionAnswerResponse.java:7-20`, `79-80`).
- 지금 엽서 요청은 반려동물 소유만 확인하고 원본 작성자를 보지 않는다(#526 배경). 프론트엔드는 `GET /members/me`의 `id`로 본인 ID를 안다(`frontend/features/member/api/memberApi.ts:5-6`, `27`).
- 다이어리 목록 응답의 일기 식별자는 `diaryId`다(`DiaryEntryResponse.java:7`, `frontend/features/diary/api/diaryReadApi.ts:26-31`).
- 운영 실행에서 브라우저 저장 업무를 빼는 상위 작업은 #200, 공통 HTTP 진입은 #385다([공통 HTTP 진입](../frontend-structure/server-entry.md)).
