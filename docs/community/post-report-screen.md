# 커뮤니티 글 상세 게시글 신고 화면

관련 이슈: [#600](https://github.com/likelion-backendschool-9th/pawmento/issues/600). 신고 API 계약은 [게시글 신고 접수](../report/post-report.md)(#112)와 [report README](../report/README.md#정한-것)를 따른다. 글 상세 화면은 [커뮤니티 화면](post-screen.md)(#104)이다.

## 한눈에
- 끝나면: 가입·로그인한 회원이 남의 글 상세에서 신고하기를 눌러 사유 6개 중 하나를 고르고 상세 사유를 적어(`OTHER`는 1~200자 필수, 다른 사유는 200자까지 선택) `POST /api/v1/reports`로 접수한다. 중복 신고와 지워진 글은 정해진 문구로 안내하고, 실패해도 고른 사유와 설명이 남는다. 내 글에는 신고하기가 없다. 데모 계정의 신고 폼은 지금 그대로다.
- 결정 필요: 없음
- 규모: 4단계, 시나리오 6개. 백엔드 신고 설명 규칙(#112-S9)도 바꾼다

## 1. 신고 창 열기와 접수 (#600-R1)
가입·로그인한 회원이 남의 글 상세에서 신고하기를 누르면 신고 사유를 고르는 창이 열리고, 사유를 골라 접수하면 접수 안내를 받는다.

#600-S1 정상: 사유를 골라 접수 [직접]
- Given 회원 B가 쓴 글 7이 있고, 회원 A가 가입·로그인한 계정으로 `/community/7`을 열었다
- When  A가 신고하기를 누른다
- Then  "게시글 신고" 창이 열리고 사유 6개(광고·홍보, 욕설·비방, 학대·불쾌한 내용, 잘못된 건강·돌봄 정보, 개인정보 노출, 기타)가 보인다. 사유를 고르기 전에는 신고 접수 버튼이 눌리지 않는다
- When  "광고·홍보"를 고르고 신고 접수를 누른다
- Then  창이 닫히고 "신고를 접수했어요."가 보인다. 개발자 도구에서 `POST /api/v1/reports`의 본문이 `{"targetType":"POST","targetId":7,"reasonType":"SPAM"}`이고 응답이 201이다

## 2. 상세 사유 (#600-R2)
상세 사유 칸은 사유와 관계없이 항상 보인다. 설명은 앞뒤 공백을 지운 뒤 200자까지다. `OTHER`는 1자 이상 적어야 접수되고, 다른 사유는 비워 둬도 된다. 비어 있으면 설명을 보내지 않는다. (고침 #600: 처음에는 `OTHER`일 때만 설명 칸을 보이고 다른 사유의 설명은 보내지 않았다. blu가 기타를 고르지 않아도 상세 사유를 적을 수 있게 정했다)

#600-S2 상세 사유와 요청 본문 [테스트]
- When  신고 API 함수를 글 `"7"`, 사유 `SPAM`으로 부른다
- Then  `POST /reports` 본문이 `{"targetType":"POST","targetId":7,"reasonType":"SPAM"}`이고 `reasonDetail`이 없다
- When  사유 `OTHER`, 설명 `"  사진 속 차량 번호가 보여요  "`로 부른다
- Then  본문의 `reasonDetail`이 `"사진 속 차량 번호가 보여요"`다
- When  사유 `OTHER`에 설명이 없거나 공백·줄바꿈만 있거나, 공백을 지운 설명이 201자다
- Then  `VALIDATION` 오류이고 요청을 보내지 않는다. 공백을 지운 설명 1자와 200자는 보낸다
- When  사유 `SPAM`에 설명 `"  광고 링크만 반복돼요  "`가 함께 들어온다
- Then  본문의 `reasonDetail`이 `"광고 링크만 반복돼요"`다
- When  사유 `SPAM`에 설명이 없거나 공백·줄바꿈만 있다
- Then  본문에 `reasonDetail`이 없다
- When  사유 `SPAM`에 공백을 지운 설명이 201자다
- Then  `VALIDATION` 오류이고 요청을 보내지 않는다 (고침 #600: 다른 사유의 설명도 보낸다)

## 3. 접수 실패 안내 (#600-R3)
이미 신고한 글을 다시 신고하면 "이미 신고한 게시글이에요.", 접수하는 사이 글이 지워졌으면 "신고할 글을 찾을 수 없어요."를 창 안에 보인다.

#600-S3 실패: 이미 신고한 글 [테스트]
- Given 신고 API가 409 `{"code":"CONFLICT","message":"이미 신고한 게시글이에요."}`를 돌려준다
- When  접수 실패 문구를 고른다
- Then  "이미 신고한 게시글이에요."다
- Given 신고 API가 409 `{"code":"CONFLICT","message":"게시글 이미지가 변경됐어요. 다시 신고해 주세요."}`를 돌려준다
- Then  "게시글 이미지가 변경됐어요. 다시 신고해 주세요."다. 409를 모두 중복 신고 문구로 바꾸지 않는다

#600-S4 실패: 접수하는 사이 지워진 글 [테스트]
- Given 신고 API가 404 `{"code":"NOT_FOUND","message":"신고할 글을 찾을 수 없어요."}`를 돌려준다
- When  접수 실패 문구를 고른다
- Then  "신고할 글을 찾을 수 없어요."다
- Given 신고 API가 본문 없는 404를 돌려준다
- Then  역시 "신고할 글을 찾을 수 없어요."다

## 4. 내 글 (#600-R4)
작성자에게는 자기 글의 신고하기가 보이지 않는다.

#600-S5 내 글에는 신고하기가 없다 [직접]
- Given S1의 회원 A가 쓴 글 8이 있다
- When  A가 `/community/8`을 연다
- Then  수정·삭제는 보이고 신고하기는 보이지 않는다

## 5. 실패해도 입력 유지 (#600-R5)
접수에 실패하면 창이 닫히지 않고, 고른 사유와 적은 설명이 남아 그대로 다시 보낼 수 있다.

#600-S6 실패 뒤 다시 보내기 [직접]
- Given 회원 A가 남의 글 상세에서 신고 창을 열고 "기타"를 고른 뒤 설명 `사진 속 차량 번호가 보여요`를 적었다
- Given 개발자 도구로 `POST /api/v1/reports`가 500을 받게 했다
- When  신고 접수를 누른다
- Then  창 안에 "신고를 접수하지 못했어요. 잠시 뒤 다시 시도해 주세요."가 보이고, "기타"와 설명이 그대로다
- When  막은 것을 풀고 다시 신고 접수를 누른다
- Then  창이 닫히고 "신고를 접수했어요."가 보이며, 요청 본문의 `reasonDetail`이 적은 설명이다

## 범위 밖
- 댓글 신고(`COMMENT`). 댓글 기능이 생기면 대상 종류와 함께 더한다
- 관리자 신고 화면(#92). `AdminScreen`은 계속 브라우저 데모 글의 신고를 본다
- 신고 내역 조회. 서버에도 내 신고 목록 API가 없다
- 이미 신고한 글을 미리 표시하기(신고하기 버튼을 "신고함"으로 바꾸기). 상세 응답에 신고 여부가 없고, 신고 여부는 접수 응답(409)으로만 안다
- 데모 계정의 신고 폼 바꾸기

## 작업 순서
1. 신고 API 함수와 실패 문구 — S2, S3, S4
   - 파일: `frontend/features/report/api/reportApi.ts`(`reportPost(postId, { reasonType, reasonDetail })`, 사유 타입과 `OTHER` 설명 검사), `frontend/features/report/utils/reportFailure.ts`(오류를 창에 보일 문구로 바꾸기), `frontend/app/composition.ts`(`reports: createReportApi(http)`), 테스트 `frontend/tests/post-report.test.ts`
   - 확인: `cd frontend && npm test && npx tsc --noEmit`
2. 서버 상세의 신고 창 — S1, S5, S6
   - 파일: `frontend/features/report/components/PostReportDialog.tsx`(사유 6개 라디오, `OTHER`일 때만 설명 칸, 실패 문구, 접수 중 버튼 막기. 설명 칸은 4단계에서 항상 보이게 바꿈, 고침 #600), `frontend/features/community/components/PostDetail.tsx`(`ServerPostDetail`에서 작성자가 아니면 신고하기와 창을 그린다), `frontend/features/community/components/CommunityScreen.tsx`(신고 API 넘기기)
   - 확인: `cd frontend && npm run lint && npm run build`, 로컬 백엔드로 S1·S5·S6. 데모 화면 코드는 바꾸지 않으므로, 데모 계정으로 지금의 신고 흐름(자유 입력 사유, 브라우저 데모 신고 목록)이 그대로인지 함께 본다
3. 서버 설명 규칙 — #112-S9 (고침 #600)
   - 파일: `backend/src/main/java/com/pawmento/report/domain/Report.java`(`OTHER`가 아닌 사유의 설명을 거절하지 않고, 공백을 지운 뒤 비면 null, 200자 초과·NUL·짝 없는 서로게이트는 거절), `ReportReason.java`·`ReportJpaEntity.java`의 "기타만 설명" 주석, `backend/src/test/java/com/pawmento/report/ReportScenarioTest.java`의 #112-S9
   - 확인: `./gradlew compileJava compileTestJava`, 바꾼 `ReportScenarioTest`만 원격 Docker
4. 화면의 상세 사유 칸 — S2, S1·S6 다시 확인
   - 파일: `frontend/features/report/api/reportApi.ts`(모든 사유의 설명을 공백을 지워 보내기, `OTHER`만 필수), `frontend/features/report/components/PostReportDialog.tsx`(설명 칸 항상 보이기, 기타일 때만 필수), `frontend/tests/post-report.test.ts`
   - 확인: `cd frontend && npm test && npx tsc --noEmit && npm run lint`, 로컬에서 S1·S6

## 정한 것
- 데모 신고 폼(`PostDetail.tsx`의 데모 상세 `<dialog>`, #104-S10)은 컴포넌트로 재사용하지 않고 데모용으로 그대로 둔다. 서버 상세에는 `PostReportDialog`를 새로 만들고, 데모 폼의 틀(`<dialog className="dialog">`를 `showModal()`로 열기, `form-stack`·`dialog-actions` 클래스, 취소·신고 접수 버튼 배치, "신고를 접수했어요." 안내)만 같게 쓴다. 데모 폼은 자유 입력 사유(500자)를 브라우저 저장소(`reportPost(actor, id, reason)`)에 넣고 관리자 데모 화면이 그 문자열을 보여 주는데, 서버 계약은 사유 6개 enum과 200자까지의 설명(`OTHER`는 필수)이라 입력 모양이 다르다. (고침 #600: 처음에는 `OTHER`만 1~200자 설명을 받았다) 한 컴포넌트로 합치면 데모 저장소와 관리자 데모 화면까지 바꿔야 하므로 이번 범위에서 뺀다.
- 서버 신고 코드는 `report` 도메인 폴더(`frontend/features/report/`)에 둔다. 문서·백엔드·프론트엔드의 도메인 이름을 같게 쓰는 [문서 규칙](../README.md#도메인-폴더)과, 신고를 `report` 도메인이 맡는 [report README 결정](../report/README.md#정한-것)을 따른다. 글 상세(`community`)는 창을 열고 닫는 자리만 둔다.
- 오류 응답은 이렇게 창 안의 문구로 바꾼다. 403·404·409·400 모두 창을 닫지 않고, 고른 사유와 설명을 그대로 둔다.

  | 응답 | 보이는 문구 | 이유 |
  | --- | --- | --- |
  | 404 `NOT_FOUND` | "신고할 글을 찾을 수 없어요." (화면이 고정) | 신고 API의 404는 대상 글 없음뿐이다(`ReportTargetNotFoundException`, #112-S7). 프록시 오류처럼 본문 없는 404도 같은 문구를 보이게 상태 코드로 고른다 |
  | 409 `CONFLICT` | 응답 `message` 그대로 | 409는 중복 신고 "이미 신고한 게시글이에요."(`DuplicateReportException`, #112-S3·S4·S5)와 "게시글 이미지가 변경됐어요. 다시 신고해 주세요."(`ReportSnapshotChangedException`, #498)가 같은 `CONFLICT` 코드를 쓴다. 상태나 코드로 중복 문구를 고정하면 이미지 변경도 "이미 신고"로 잘못 보인다 |
  | 403 | 응답 `message` 그대로 | `FORBIDDEN` "내 글은 신고할 수 없어요."(`OwnTargetReportException`)는 내 글에 버튼이 없어 화면에서는 생기지 않는다. 약관 동의 게이트를 켜면 오는 403 `CONSENT_REQUIRED`(`ConsentGateFilter`)는 공통 HTTP 설정이 받아 동의 화면으로 보내므로(`frontend/app/composition.ts`, #506-S12) 창에서 다루지 않는다 |
  | 400 `VALIDATION` | 응답 `message` 그대로 | 화면 검사(S2)를 통과한 뒤의 400은 서버 규칙(NUL 문자 등, #112-S9)이라 서버 문구가 더 정확하다 |
  | 401 `UNAUTHORIZED` | 로그인 화면으로 이동 | 글 상세의 삭제와 같은 `isLoginRequired`(코드 `UNAUTHORIZED`를 본다)·`useLoginRedirect` 흐름이다 |
  | 그 밖(500·네트워크 오류·응답 형식 오류) | "신고를 접수하지 못했어요. 잠시 뒤 다시 시도해 주세요." | 서버 내부 문구를 보이지 않는다 |
- `#104-S10`의 "신고하기가 보이지 않는다"는 데모가 아닌 계정(HTTP 세션)에서 남의 글에 신고하기가 보이는 것으로 바뀐다 ([커뮤니티 화면](post-screen.md)에 고침 #600).
- 신고하기 버튼은 남의 글 상세에서 작성자·날짜 줄 오른쪽, 내 글이면 수정·삭제가 있는 자리에 같은 모양의 버튼으로 둔다. 본문 아래 텍스트 링크 안과 비교해 blu가 정했다(#600).
- 상세 사유는 모든 사유에서 받는다. 서버도 `OTHER`가 아닌 사유의 설명을 거절하지 않고, 공백을 지운 뒤 비었으면 저장하지 않으며(null) 200자를 넘거나 NUL·짝 없는 서로게이트가 있으면 400이다(#112-S9 고침 #600). 처음 #112는 신고자가 남의 글이나 개인정보를 옮겨 적는 일을 줄이려고 `OTHER`만 설명을 받았으나, 사유를 고른 뒤에도 덧붙일 말이 있는 경우를 받기로 blu가 정했다.
- 사유 이름은 백엔드 `ReportReason`의 주석과 같게 쓴다: `SPAM` 광고·홍보, `ABUSE` 욕설·비방, `HARMFUL` 학대·불쾌한 내용, `MISINFO` 잘못된 건강·돌봄 정보, `PRIVACY` 개인정보 노출, `OTHER` 기타.

## 가정
- 설명 길이는 JavaScript `trim()` 뒤의 `length`로 센다. 서버의 `String.length()`와 같은 UTF-16 단위라 이모지는 2자로 센다. 설명 칸의 `maxLength`도 200이다.
- 사유를 바꿔도 적은 설명은 그대로 둔다. 설명 칸은 사유와 관계없이 보이고, 기타를 골랐을 때만 필수 표시를 한다.
- 창을 닫았다 다시 열면 사유와 설명을 비운다. 접수에 성공해도 비운다.
- 404를 받아도 글 상세를 "게시글을 찾을 수 없어요"로 바꾸지 않는다. 창 안에 문구만 보이고, 창을 닫으면 상세가 남는다.
- 신고하기는 비로그인에게 보이지 않는다. 프론트 `app/(app)` 전체가 로그인을 요구한다.
- 접수 중에는 신고 접수 버튼을 막아 같은 요청이 두 번 가지 않게 한다. 두 번 가도 서버가 409로 막는다(#112-S5).

## 참고
- 접수 계약: `POST /api/v1/reports`, 본문 `{"targetType":"POST","targetId":<숫자>,"reasonType":"<사유>","reasonDetail":"<설명, OTHER는 필수이고 다른 사유는 있을 때만>"}`, 성공 201 `{"reportId": <숫자>}`([게시글 신고 접수](../report/post-report.md) #112-S1). `targetId`는 JSON 정수만, 문자열 값은 JSON 문자열만 받는다(`CreateReportRequest`).
- 사유는 대문자 이름만 받는다(`ReportReason.from`). 설명은 모든 사유에서 받고, `OTHER`만 1자 이상 필수다(#112-S9 고침 #600).
- 오류 본문은 공통 형식 `{code, message}`이고([백엔드 예외 규칙](../backend-exceptions.md)), 프론트 `ApiError`가 `status`·`code`·`message`로 받는다. 본문이 없으면 `message`는 상태별 기본 문구다(`apiClient.ts`의 `defaultMessage`).
- 같은 회원이 같은 글을 처리 대기 중에 다시 신고하면 409다. 기각된 뒤에는 글이 그사이 고쳐졌을 때만 다시 받는다(#112-S3·S4).
- 신고 여부와 건수는 신고한 본인 말고는 알리지 않는다([report README](../report/README.md#정한-것)). 상세 응답에도 신고 여부가 없다.
- 데모 상세의 신고 폼은 `life.app.dependencies.life.reportPost(actor, postId, reason)`로 브라우저 저장소에 넣고, 같은 회원의 두 번째 신고는 "이미 신고한 게시글이에요."로 막는다(`frontend/mocks/handlers/lifeUseCases.ts`, #12-S8).
