# 가입 약관·개인정보·위치정보 동의

관련 이슈: [#506](https://github.com/likelion-backendschool-9th/pawmento/issues/506)

## 한눈에
- 끝나면: 이메일로 가입할 때 필수 동의 3개(서비스 이용약관, 개인정보 수집·이용, 만 14세 이상)에 체크해야 가입되고, 위치정보 이용약관은 선택으로 함께 받는다. 위치정보에 동의하지 않은 회원은 위치 기능을 처음 쓸 때 동의하면 바로 쓸 수 있다. 소셜로 처음 들어온 회원, 이미 가입해 있던 회원, 약관이 바뀐 뒤의 회원은 동의 화면을 거쳐야 앱을 쓸 수 있다. 회원마다 어떤 약관의 몇 번째 버전에 언제 동의했는지 남는다.
- 결정 필요: Q1(소셜로 처음 들어와 동의하지 않고 나갈 때 계정 처리), Q2(약관 본문을 둘 곳), Q3(전체 철회의 파기·진행 상태와 완료 계약, [상세 계획](../diary/location-consent-revocation.md))
- 규모: 8단계

## 질문
- Q1: 소셜로 처음 들어온 회원은 동의 전에 이미 회원 행(이메일·닉네임)이 생긴다. 이 회원이 동의 화면에서 "동의하지 않음"을 누르면 어떻게 할지. 제안: **이 기능 뒤에 소셜로 막 가입해 아직 동의하지 않은 회원만 30일 보관 없이 지운다.** 동의하지 않은 사람의 개인정보를 남겨 두지 않기 위해서다. 회원 행을 바로 지우지 않고, 일반 탈퇴(#155)와 같은 절차(반려동물 넘기기, 가족에서 빠지기, 토큰 막기)로 탈퇴시키되 보관이 이미 끝난 시각으로 적어 다음 하드 삭제가 작성물까지 지우게 한다. 막기를 껐다 켠 사이 가족 가입·글쓰기를 했어도 관계와 기록이 주인 없이 남지 않는다(#511, 고침 #506: #532 리뷰). 이런 회원은 가입할 때 `consent_version`을 0으로 두어 구분하고, 0은 **막기(R3)가 켜진 뒤의 소셜 가입에만** 쓴다. 막기 전에 0으로 가입한 회원은 그사이 반려동물·다이어리를 만들 수 있어 바로 지우면 기록까지 사라지기 때문이다(#519 리뷰). 이미 기록이 있을 수 있는 기존 회원(`null`, 동의 없이 이메일 가입한 회원 포함)과 옛 버전에 동의한 회원은 동의하지 않으면 로그아웃만 하고, 계정을 지우려면 일반 탈퇴(#155)를 쓴다. 기존 회원을 바로 지우면 반려동물·다이어리까지 사라지기 때문이다. (답에 따라 #506-S10이 달라짐)
- Q2: 약관 본문을 어디에 둘지. 제안: **프론트엔드에 정적 페이지로 둔다**(`/terms/service`, `/terms/privacy`, `/terms/location`). 서버는 버전 번호만 안다. 본문이 바뀌면 프론트 페이지와 서버의 버전 번호를 같은 PR에서 함께 올린다. DB에 본문을 저장하면 운영자 화면까지 필요해져 범위가 커진다. (답에 따라 #506-S11과 작업 순서 6이 달라짐)
- Q3: 위치 동의 전체 철회 시 산책과 본인이 작성한 다이어리 AUTO/MANUAL 위치·핀을 제거하고 사진·본문은 보존한다. 본인 업로드 사진의 GPS 후보와 그 사진에 근거한 위치도 파기한다. 상세 범위·가족 이탈·원본 정리·재동의는 [#597 계획](../diary/location-consent-revocation.md)을 따른다. 회원 담당과 202 진행 응답·상태 조회·전체 완료 판정을 함께 검토한다. (고침 #597: 사용자 결정에 따른 수동 위치 포함·파기 완료 경계 구체화)

## 1. 동의 항목과 버전 (#506-R1)
서버는 지금 받아야 하는 동의 항목과 각 항목의 버전을 알려 준다. 로그인하지 않아도 볼 수 있다.

#506-S1 정상 [테스트]
- When  `GET /api/v1/consents/policy`를 부른다(로그인 없이)
- Then  200과 `version: 1`, `items`를 받는다
- Then  `items`는 `TERMS_OF_SERVICE`, `PRIVACY`, `AGE_14`, `LOCATION` 4개다. 앞의 3개는 `required: true`, `LOCATION`은 `required: false`다 (고침 #506: 12/3 — 위치정보는 선택) 각 항목에 `version`과 본문 주소(`path`, 예: `/terms/location`)가 있다. `AGE_14`는 본문이 없어 `path: null`이다

## 2. 이메일 가입 때 동의 (#506-R2)
이메일 가입 요청에 동의 버전과 동의한 항목을 함께 보낸다. 필수 항목이 하나라도 빠지면 가입되지 않는다.

#506-S2 정상 [테스트]
- When  `POST /api/v1/auth/signup`에 기존 본문과 함께 `"consent": {"version": 1, "agreed": ["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}`를 보낸다
- Then  201로 가입된다
- Then  `member_consent`에 그 회원의 행이 4개 생긴다(항목, 항목 버전, 동의 시각)
- Then  `member.consent_version`이 1이고 `member.location_consent_version`도 1이다
- When  `LOCATION`을 빼고 필수 3개만 보낸다
- Then  201로 가입되고 `member_consent`는 3줄, `member.location_consent_version`은 null이다 (고침 #506: 12/3 — 위치정보는 선택)
- Then  어느 경우든 `member.consent_version`은 1이다. 이어서 로그인하면 동의 화면 없이 `GET /api/v1/diaries?petId=…`처럼 다른 API를 바로 쓸 수 있다

#506-S3 필수 누락 [테스트]
- When  `agreed`에서 `PRIVACY`를 뺀다
- Then  400과 `code: "VALIDATION"`, "필수 약관에 모두 동의해 주세요." 문구를 받는다
- Then  `member`·`member_consent`에 행이 생기지 않는다
- When  `consent`를 아예 보내지 않는다(이 기능 전의 화면)
- Then  201로 가입되지만 `member.consent_version`은 null이고 `member_consent`에 행이 없다. 기존 회원(S7)과 같이 막기가 켜지면 동의 화면을 거쳐야 앱을 쓴다 (고침 #506: 12/3 — 기존 가입 화면과 다른 도메인 테스트가 깨지지 않게 400 대신 동의 없이 가입. #519 리뷰 — 0으로 두면 막기 전에 기록을 만든 회원이 "동의하지 않음"으로 함께 지워질 수 있어 null)

#506-S4 옛 버전 [테스트]
- Given 서버의 동의 버전이 2로 올라갔다
- When  화면이 예전에 받은 `version: 1`로 가입을 보낸다
- Then  409와 `code: "CONSENT_OUTDATED"`, "약관이 바뀌었습니다. 다시 확인해 주세요." 문구를 받고 가입되지 않는다
- When  옛 화면이 지금은 없는 항목 이름을 함께 보낸다
- Then  항목 이름 확인(400)보다 버전 확인이 먼저라 같은 409를 받는다. 화면은 정책을 다시 불러온다 (고침 #506: #519 리뷰)
- 테스트는 지금 버전이 1이라 `version: 0`을 옛 버전으로 보낸다

## 3. 동의 전에는 막기 (#506-R3)
로그인은 됐지만 지금 버전에 동의하지 않은 회원은 정해진 몇 개 API 말고는 쓸 수 없다. 소셜로 처음 들어온 회원, 동의 없이 이메일 가입한 회원(S3, `null`), 이미 가입해 있던 회원, 약관이 바뀐 뒤의 회원이 모두 여기에 해당한다. 막기는 설정 `pawmento.member.consent-gate.enabled`로 켜고, 기본은 꺼져 있다. 아래 시나리오는 켠 상태다. (고침 #506: 12/3 — 프론트 동의 화면 전에 켜면 모두 막힘)

#506-S5 소셜 첫 로그인 [테스트]
- Given 카카오로 처음 로그인해 회원이 만들어졌다(#40-S1). `member.consent_version`은 0(가입 동의 대기)이다
- When  그 쿠키로 `GET /api/v1/diaries?petId=…`를 부른다
- Then  403과 `code: "CONSENT_REQUIRED"`를 받는다
- When  `GET /api/v1/members/me`를 부른다
- Then  200이고 응답에 `consentRequired: true`가 있다

#506-S6 막지 않는 API [테스트]
- Given S5의 회원
- Then  `GET /api/v1/members/me`, `GET /api/v1/consents/policy`, `POST /api/v1/members/me/consents`, `POST /api/v1/auth/logout`, `DELETE /api/v1/members/me`(탈퇴), `POST /api/v1/members/me/consents/decline`은 403 없이 동작한다
- Then  로그인이 필요 없는 API(가입, 로그인, 공개 조회)도 그대로다

#506-S7 기존 회원 [테스트]
- Given 이 기능 전에 가입해 `member.consent_version`이 null인 회원
- When  로그인한 뒤 다른 API를 부른다
- Then  S5와 같이 403 `CONSENT_REQUIRED`다. 로그인 자체는 성공한다

#506-S8 약관 개정 [테스트]
- Given `consent_version: 1`인 회원이 있고 서버의 동의 버전이 2로 올라갔다
- Then  그 회원도 S5와 같이 막힌다. 막기는 요청마다 DB를 보므로 다시 로그인하지 않은 같은 쿠키로도 막힌다
- 테스트는 지금 버전이 1이라 서버 버전을 올릴 수 없어, 회원의 `consent_version`을 지금과 다른 값(2)으로 바꿔 흉내 낸다

## 4. 동의하기 (#506-R4)
막힌 회원은 동의 화면에서 지금 버전에 동의하고 바로 앱을 쓴다.

#506-S9 정상 [테스트]
- Given S5의 회원
- When  `POST /api/v1/members/me/consents`에 `{"version": 1, "agreed": [필수 3개]}`를 보낸다(위치정보는 함께 보내도 된다)
- Then  204를 받고 `member.consent_version`이 1이 되며 `member_consent`에 보낸 항목만큼 행이 더해진다
- Then  다시 로그인하지 않아도 같은 쿠키로 다른 API가 된다
- 필수 누락은 S3, 옛 버전은 S4와 같은 응답이다

#506-S10 동의하지 않음 (Q1) [테스트]
- Given S5의 회원(`consent_version: 0`. 0은 막기가 켜진 뒤의 소셜 가입에만 생긴다)
- When  `POST /api/v1/members/me/consents/decline`을 부른다
- Then  204와 쿠키 삭제를 받고, 그 회원은 일반 탈퇴(#155-S1)처럼 탈퇴되며 반려동물은 가족에게 넘어가고 다른 반려동물의 가족에서 빠진다. 탈퇴 시각은 보관이 이미 끝난 시각(지금 − 30일)이라 복구 안내 없이 로그인·복구가 막히고, 예전 토큰은 401이다
- Then  다음 하드 삭제(#155-R6)가 그 회원과 작성물(#511), `social_account`·`member_consent`를 지우고 소셜 계정을 연결 끊기 대상(`social_unlink_retry`)에 남긴다. 회원 행을 이 요청에서 직접 지우지 않는다 (고침 #506: #532 리뷰 — 막기를 껐다 켠 사이 생긴 가족 관계·글이 주인 없이 남지 않게)
- `Content-Type: application/json`이 아니면 415다. 탈퇴(#155-S3)처럼 다른 사이트의 폼으로 계정을 지우지 못하게 한다
- Given 기존 회원(S7, `null`. 동의 없이 이메일 가입한 S3 회원과 막기 전 소셜 가입 회원 포함)이거나 옛 버전에 동의한 회원(S8)
- Then  같은 요청은 쿠키만 지우고 회원과 기록은 그대로다

## 5. 화면 (#506-R5)
가입 화면과 동의 화면에 같은 동의 목록을 보인다.

#506-S11 가입 화면 [직접]
- When  이메일 가입 화면을 연다
- Then  "전체 동의"와 체크박스 4개(필수 3개, "(선택) 위치정보 이용약관")가 보인다. 각 항목 옆 "보기"를 누르면 본문이 새 화면으로 열린다(Q2)
- Then  필수 3개를 체크하면 가입 버튼이 눌린다. "전체 동의"는 4개를 한 번에 켜고 끈다

#506-S12 동의 화면으로 보내기 [직접]
- When  소셜 첫 로그인을 마치거나, 어떤 API든 403 `CONSENT_REQUIRED`를 받는다
- Then  화면이 `/consent`로 간다. S11과 같은 목록과 "동의하고 시작하기", "동의하지 않음"이 보인다
- Then  동의하면 원래 가려던 화면(없으면 홈)으로 간다. "동의하지 않음"은 Q1의 안내를 보인 뒤 로그인 화면으로 간다

## 6. 위치정보 동의 (선택) (#506-R6)
위치정보 이용약관은 가입 때 선택으로 받는다. 동의하지 않은 회원은 위치 기능을 처음 쓸 때 동의하고 바로 쓴다. 동의하지 않으면 위치 기능만 쓸 수 없고 다른 기능은 그대로 쓴다. 마이페이지에서 철회할 수 있다. (12/3 결정)

#506-S13 위치 동의 상태 [테스트]
- Given 위치정보에 동의하지 않고 가입한 회원(S2)
- When  `GET /api/v1/members/me`를 부른다
- Then  응답에 `locationConsentRequired: true`가 있다. 위치정보에 동의한 회원은 `false`다

#506-S14 나중에 동의 [테스트]
- Given S13의 회원
- When  `POST /api/v1/members/me/consents/location`에 `{"version": 1}`을 보낸다
- Then  204를 받고 `member.location_consent_version`이 1이 되며 `member_consent`에 `LOCATION` 행이 더해진다
- Then  옛 버전이면 S4와 같이 409 `CONSENT_OUTDATED`다

#506-S15 동의 없이 위치 기능 [테스트]
- Given S13의 회원이거나, 위치정보 이용약관이 개정돼 `location_consent_version`이 옛 버전인 회원(재동의)
- When  산책 시작(`POST /api/v1/maps/walks`), 산책 좌표 보내기, 다이어리에 위치 붙이기(사진 위치 포함)를 부른다
- Then  403과 `code: "LOCATION_CONSENT_REQUIRED"`를 받고 아무것도 저장되지 않는다
- Then  화면은 이 코드를 받으면 위치정보 이용약관 동의 시트를 띄우고, 동의하면 같은 동작을 다시 한다
- 정보 지도의 "내 위치"는 위치를 서버에 저장하지 않지만 화면이 `locationConsentRequired`를 보고 같은 동의 시트를 먼저 띄운다
- 산책은 시작·좌표 보내기 모두 반려동물·산책 권한을 먼저 확인한 뒤 동의를 확인한다. 남의 반려동물이나 산책이면 지금처럼 403(권한)·404다. 다이어리·사진 위치는 #596·#597에 맞춰 연결한다 (고침 #506: 작업 순서 8-1)

#506-S15 철회와 겹친 산책 시작 [테스트·동시성]
- Given 산책 시작이 동의 확인을 통과하고 아직 산책을 저장하지 않았다
- When  그 사이 같은 회원이 위치정보 동의를 철회한다
- Then  철회는 산책 시작이 커밋될 때까지 기다린다. 철회가 커밋된 뒤에 이전 동의로 산책이 저장되지 않는다. 먼저 커밋된 산책은 #597의 전체 철회 작업이 지운다 (#595 리뷰, #597 경합 2·3)

#506-S16 철회 (Q3) [테스트]
- Given 위치정보에 동의한 회원
- When  [#597 계약](../diary/location-consent-revocation.md)의 버전 2 준비를 확인하고 요청 식별 키·예상 동의 세대를 유지하여 `DELETE /api/v1/members/me/consents/location`을 부른다
- Then  키/예상 세대 없는 구 DELETE는 #597의 브리지에서 대조 기록과 409로 처리하며, 처음 수신했어도 현재 동의를 무효화하거나 새 위치를 파기하지 않는다. 근거로 확정한 과거 세대만 파기 작업·독립 저널에 연결한다. 브리지 전 철회는 확보된 운영 근거로 이관하며, 이력이 불명확하면 위치 공개와 버전 2 전환을 보류한다 (고침 #597: 구 철회 후 재동의로 파기 대상이 누락되지 않도록 전환 경로 명시)
- Then  버전 2 미공개 전환 기간에도 약관 제8조의 실제 문의처에서 본인·현재 철회 의사를 확인하여 새 전체 철회를 접수한다. #597의 동일 내부 명령·세대/멱등성·저널로 이용 중단과 파기를 연결하고, 과거 이관 완료를 기다리지 않는다. 접수/진행/완료 안내는 구분하며 내부 처리 기반·문의처는 브리지 전환 전에 준비한다 (고침 #597: 전환 기간의 신규 철회 접수 경로)
- Then  #595의 기존 204는 동의 버전 제거만 의미하며 전체 파기 완료로 해석하지 않는다. 버전 2는 독립 철회 저널과 전체 정리 연결이 준비된 서버에서만 공개하고 구/신 클라이언트 조합을 확인한다 (고침 #597: 구 204와 파기 완료 계약 분리)
- Then  동의 무효화와 파기 작업 수락 뒤 `member.location_consent_version`은 null이 되며 위치 기능은 S15와 같이 막힌다. 정리가 남으면 202 PROCESSING, 모든 대상의 파기가 확인되면 204로 구분한다. 회원 조회의 locationRevocationStatus로 재진입 시 상태를 확인한다
- Then  새로운 If-Match 불일치는 412 PRECONDITION_FAILED이며, 같은 멱등 키의 다른 세대 재사용/처리 중 재동의는 409다. 동일 작업 재시도는 새 동의를 지우지 않는다 (고침 #597: 조건 실패와 업무 충돌 분리)
- Then  산책·다이어리 AUTO/MANUAL·사진 후보·파생 장소명/핀·확인자료의 범위와 파일 정리·멱등 재시도·재동의는 [#597 계획](../diary/location-consent-revocation.md)을 따른다. 사진·일기는 유지하며 공통 완료 응답은 모든 담당의 정리가 연결된 뒤 개방한다 (고침 #597: 일부 정리를 전체 파기 완료로 응답하지 않음)
- Then  `member_consent`의 동의 이력은 남긴다(언제 동의했는지 기록). 동의 버전 제거와 이력 보존은 기존 #506 작업 순서 7 계약이며, 철회 범위의 위치 이용·제공사실 확인자료 파기는 #510·#597에서 별도로 처리한다

## 범위 밖
- 마케팅 정보 수신 같은 선택 동의: 보낼 일이 생기면 항목을 더한다. 이때 `member_consent.item`에는 Hibernate가 만든 CHECK 제약(지금 4개 값)이 있어 `ddl-auto: update`로는 바뀌지 않는다. 항목을 더할 때 제약을 직접 고친다 (#519 리뷰)
- 만 14세 미만 가입과 법정대리인 동의: 만 14세 이상만 가입하게 한다
- 동의 철회 화면(마이페이지): 마이페이지 햄버거 메뉴 이슈에서 다룬다. 필수 동의를 철회하는 것은 탈퇴와 같다
- 위치정보 이용·제공사실 확인자료의 자동 기록, 보유기간, 열람·파기 흐름: 지금 기능이 없다. [#510](https://github.com/likelion-backendschool-9th/pawmento/issues/510)에서 구현하고, 출시 전에 실제 동작과 최종 위치정보 이용약관 제6·8조를 대조한다 (고침 #506: #507 리뷰)
- 위치기반서비스사업 신고 등 법적 절차: 출시 전에 팀이 확인한다. 이 문서의 약관 초안은 법률 검토를 대신하지 않는다
- ~~사진별 위치 사용 동의(media, #33-S13): 그대로 둔다. 가입 동의와 별개로 사진마다 받는다~~ 사진 위치도 이 위치정보 동의로 판단한다. 사진마다 따로 묻지 않는다. 약관 제3조·제4조·제5조·제7조와 개인정보 동의 3항·5항은 첫 공개(12/10) 전이라 버전 1 본문을 고쳤다(#703). 공개 뒤 개정 기준은 [#678 계획](../diary/photo-location-auto.md#약관-678-r8)을 따른다 (고침 #678: 사진별 동의를 회원 위치 동의로 대체)

## 작업 순서
1. 문서와 약관 초안 — 이 문서, [서비스 이용약관](../legal/service-terms.md)·[개인정보 수집·이용 동의](../legal/privacy-consent.md)·[위치정보 이용약관](../legal/location-terms.md) 초안
2. 동의 정책과 저장, 이메일 가입 — S1~S4
   - 파일: `member/domain`의 `ConsentItem`(enum)·`ConsentPolicy`(현재 버전과 항목 버전), 새 테이블 `member_consent`, `member.consent_version` 컬럼, `SignUpMemberRequest`의 `consent`, `SignUpMemberService`, 새 `ConsentController`(`GET /consents/policy`), `PublicEndpoints`, `ErrorCode`에 `CONSENT_OUTDATED`
   - 확인: `./gradlew test --tests '*SignUpConsentScenarioTest'`
3. 동의 전 막기와 동의하기 — S5~S10
   - 파일: `global/security`의 동의 확인 필터(인증 뒤, 막지 않는 API 목록, 설정으로 켜고 끔), 회원의 `consent_version`을 읽는 포트(기존 `AuthVersionReader`처럼 한 번의 조회), `MemberResponse`의 `consentRequired`, `SocialLoginMemberService`(막기가 켜져 있을 때만 새 소셜 회원을 `consent_version` 0으로), 새 `AgreeConsentUseCase`·`DeclineConsentUseCase`, `ErrorCode`에 `CONSENT_REQUIRED`
   - 확인: `./gradlew test --tests '*ConsentGateScenarioTest'`
4. 가입 화면 체크박스 — S11
   - 파일: `frontend/app/(auth)/sign-up`, 동의 목록 컴포넌트
5. 동의 화면과 403 처리 — S12
   - 파일: 새 `/consent` 화면, API 클라이언트의 403 `CONSENT_REQUIRED` 처리, 소셜 콜백 뒤 이동
   - 이 단계가 개발 서버에 들어간 뒤 `pawmento.member.consent-gate.enabled`를 켠다(배포 설정). 서버 `.env`의 `PAWMENTO_MEMBER_CONSENT_GATE_ENABLED=true`로 켠다. 이 값은 `application.yml`과 `compose.yaml`·`compose.prod.yaml`의 백엔드 환경 변수 목록에 있어야 컨테이너에 전달된다 (고침 #506: 처음에는 목록에 빠져 있어 `.env`로 켤 수 없었음)
6. 약관 본문 페이지 — S11의 "보기"
   - 파일: `/terms/service`, `/terms/privacy`, `/terms/location` 정적 페이지(Q2). 내용은 1단계 초안을 팀이 확정한 것
   - 서비스 이용약관 제10조③·제11조와 개인정보 동의 4항(탈퇴 30일 뒤 전체 삭제)은 [회원 탈퇴](withdrawal.md) 작업 순서 6의 3단계와 스케줄러가 켜진 뒤에 공개한다 (고침 #511: #518 리뷰) → 약관은 모든 기능을 갖춰 배포하는 12/10(발표일) 기준으로 쓰기로 해, 이 조항들을 #637에서 먼저 넣었다. 대신 스케줄러를 12/10 배포 전에 켜고, 늦어지면 공개 전에 본문에서 뺀다 (고침 #506: 12/4 결정, #637 리뷰)
   - 개인정보 처리방침(누구나 보는 공개 문서) 초안과 `/privacy-policy` 페이지도 이 단계에서 더한다
7. 위치정보 동의 저장과 API — S13, S14, S16의 동의 부분
   - 파일: `member.location_consent_version` 컬럼, `MemberResponse`의 `locationConsentRequired`, 새 `AgreeLocationConsentUseCase`·`RevokeLocationConsentUseCase`, 다른 도메인이 묻는 입력 포트 `CheckLocationConsentUseCase`(막는 곳)·`GetLocationConsentUseCase`(값으로 고르는 곳, 고침 #678), `ErrorCode`에 `LOCATION_CONSENT_REQUIRED`
8. 위치 기능에서 동의 확인 — S15, S16의 파기 부분(Q3). 다이어리·미디어 파기와 PROCESSING/완료 응답·조회 상태는 [#597](../diary/location-consent-revocation.md)에 맞춰 산책·확인자료 담당과 연결한다. 모든 담당 정리 전에 전체 완료 응답을 개방하지 않는다 (고침 #597: 전체 철회 연결 순서)
   - 저장을 막는 곳(map 산책 시작·좌표, diary 위치 붙이기)은 `CheckLocationConsentUseCase`(회원 행 공유 잠금, 미동의 403)를 부른다. 동의 여부로 처리 방식만 고르는 곳(media 업로드 세션의 사진 위치 후보)은 `GetLocationConsentUseCase`(잠그지 않음, 예외 없음, 결과 `GetLocationConsentResult`)를 부른다. 도메인마다 PR을 나누고 각 담당에게 리뷰를 받는다 (고침 #678: #689 리뷰 — 두 포트의 쓰임을 나눔)
   - 화면: 위치 기능 진입 때 `locationConsentRequired`면 동의 시트, 403 `LOCATION_CONSENT_REQUIRED`도 같은 시트
   - 8-1 산책 막기: map의 `RequireLocationConsentPort`가 산책 시작·좌표 보내기에서 묻는다(S15). 설정 `pawmento.location.consent-gate.enabled`(위치 기능 전체가 같이 읽음, 고침 #678: 이전 이름 `pawmento.map.walk-location-consent.enabled`)(기본 false)가 켜졌을 때만 확인한다. 기존 회원 대부분이 아직 위치 동의가 없어, 8-2 화면(동의 시트·403 처리)이 개발 서버에 들어간 뒤 켠다. 동의 전 막기 설정과 같은 방식이다(#621 리뷰). 철회할 때의 산책 파기는 map의 `PurgeWalksUseCase`를 #597 공통 철회 작업에 연결할 때 한다. 확인: `./gradlew test --tests '*WalkStartPointsRaceTest' --tests '*WalkStartEndScenarioTest'` (고침 #506: 도메인별로 나눔)

9. 위치 동의 세대와 전체 철회 기반 — [#774](https://github.com/likelion-backendschool-9th/pawmento/issues/774) ([#597 계획](../diary/location-consent-revocation.md)의 개발 순서 2). 공개 `DELETE`의 응답 계약은 바꾸지 않는다
   - 9-1 동의 세대(#597-S5 일부): `member.location_consent_revision`(기본 0). 동의할 때마다 1 오르고 철회해도 내려가지 않는다. 동의 조회 `GetLocationConsentUseCase`의 결과에 `revision`을 더해 diary·media가 기존 포트 그대로 받는다. 이미 동의한 상태에서 다시 동의해도(동의 시트를 두 번 누름) 세대가 오른다. 그래서 다른 기기가 들고 있던 옛 세대의 철회는 412, 저장 전 확인은 STALE로 안전하게 실패한다. 9-2·9-3을 쓰는 화면은 이를 "다른 곳에서 위치 동의 상태가 바뀌었어요. 다시 확인해 주세요"로 안내하고 회원 상태를 다시 읽는다 (고침 #774: #789 리뷰) 확인: `LocationConsentScenarioTest`의 #597-S5
   - 다이어리 가족 조회의 [#1049 철회 기준](../diary/default-family-location-sharing.md#계정-철회와-가족-조회-기준)은 실제 철회 이력을 사용한다. #1049 적용 이후 계정 철회는 기존 위치·기억핀 파기를 포함한다. 철회 시점·당시 세대, 동의 무효화와 전체 철회 작업 접수를 같은 트랜잭션에서 기록한다. 현재 세대 비교는 신규 저장·철회 요청 검증에 계속 사용한다. (고침 #1049)
   - 9-2 철회 작업과 내부 철회 명령: (회원, 멱등 키, 예상 세대)로 동의 무효화와 작업 생성을 한 트랜잭션에 저장한다. 같은 키 재시도는 같은 작업, 같은 키를 다른 세대에 쓰면 충돌, 세대가 다르면 `STALE_CONSENT_REVISION`이다. 처리 중 재동의는 409. 위치만 동의하는 `POST /me/consents/location`과, 위치를 포함한 약관 재동의 `POST /me/consents`(#506-S9) 둘 다 막는다 (고침 #774: #816 리뷰)
     - 구현: 새 테이블 `location_revocation`(회원, `idempotency_key`, `expected_revision`, `status` PROCESSING·COMPLETED, 생성·완료 시각. 유니크 (회원, 키)·(회원, 세대), 회원 외래 키). `RevokeLocationConsentUseCase.revokeAll`이 회원 행을 잠그고 ① 같은 키면 원래 작업(세대가 다르면 409) ② 세대가 다르면 STALE ③ 같은 세대의 작업이 있으면 그 작업 ④ 아니면 동의 무효화·확인자료 삭제·작업 생성 순서로 판단한다. 동의 조회 결과에 `revocationStatus`(가장 최근 작업, 없으면 NONE)를 더한다. 하드 삭제는 회원보다 먼저 작업 행을 지운다. 위치는 넣지 않는다(#597-R9). 공개 DELETE(#595)의 동작은 그대로다
     - 확인: `LocationConsentScenarioTest`의 #597-S5(처리 중 재동의 409, 같은 키 다른 세대 409, STALE, 같은 키 재시도), #597-S4(중복·다른 기기 같은 세대는 작업 하나), `HardDeleteWithdrawnMembersTest`의 #155-S14
   - 9-3 회원 위치 게이트(#597-S3 일부): 회원 단위 advisory lock(별도 풀, 획득 제한 시간, 실패 503, 잠금 순서 회원 → pet), 게이트 안 세대 재검사, 철회 수락도 같은 게이트에서 한다
     - 구현: 입력 포트 `MemberLocationGateUseCase.execute(memberId, action)`. 회원 단위 PostgreSQL 세션 advisory lock(`hashtextextended('member-location:' || id)`)을 게이트 전용 풀(`member-location-gate`, 4개)의 연결이 쥐어 외부 요청 동안에도 유지한다. 5초 안에 못 잡거나 일을 마친 뒤 게이트 연결이 끊겼으면 `MemberLocationGateUnavailableException`(503). 트랜잭션 안에서 부르면 `IllegalStateException`, 같은 스레드에서 겹쳐 잡지 않는다. 잠금을 확실히 풀지 못하면 물리 연결을 버려 세션 종료로 풀리게 한다
     - 게이트 안 재검사: `CheckLocationConsentUseCase.requireConsent(memberId, expectedRevision)`. 동의가 없으면 403, 세대가 다르면 `LocationConsentChangedException`(409). 세대 없는 기존 `requireConsent(memberId)`는 #776에서 호출처를 옮길 때까지 남긴다 (고침 #776: diary·media 호출처는 옮겼고, map의 산책·핀 쓰기가 아직 써서 남긴다)
     - 전체 철회 `revokeAll`은 게이트를 먼저 잡고 수락 트랜잭션(`LocationRevocationAcceptor`)을 커밋한 뒤 게이트를 놓는다. 그래서 게이트 안에서 진행 중인 쓰기·외부 전송이 끝난 뒤에 수락되고, 수락 뒤 온 이전 세대 쓰기는 재검사에서 막힌다
     - diary·media·네이버 주소 조회에 게이트를 거는 것은 [#776](https://github.com/likelion-backendschool-9th/pawmento/issues/776)이다. 다이어리 반려동물 게이트와 같이 쓸 때는 회원 게이트 → 반려동물 게이트 순서로 잡는다
     - 철회 처리 중 회원 조회(#776): 입력 포트 `FindLocationRevokingMembersUseCase.find(memberIds)`가 받은 회원 중 가장 최근 전체 철회가 PROCESSING인 id를 돌려준다. 다른 도메인이 위치를 보여 주기 전에 묻는다([경합 5](../diary/location-consent-revocation.md)). 회원 행을 읽지 않아 하드 삭제된 작성자도 오류 없이 빠진다
     - 확인: `LocationConsentScenarioTest`의 #597-S3 두 개(게이트에서 기다리는 철회, 재검사와 트랜잭션 안 거절)
     - #776에서 맞출 것 (#818 리뷰)
       - 연결 단절: 일을 하는 도중 게이트 연결이 끊기면 그 순간 잠금이 풀린다. DB 쓰기는 게이트 안 재검사(`FOR SHARE`)가 막지만, 외부 전송(네이버 요청)이 진행 중이면 전체 철회가 그보다 먼저 수락될 수 있고 끝난 뒤의 503은 이 순서를 되돌리지 못한다. 그래서 [경합 7](../diary/location-consent-revocation.md)은 아직 충족하지 않았다. 외부 전송에 게이트를 붙이기 전에 다이어리 반려동물 게이트의 예약 방식으로 연결이 끊겨도 잠금을 유지하게 맞춘다. (고침 #776: 게이트는 #776에서 먼저 붙였다. 붙이기 전보다 나빠지는 곳은 없고, 예약 방식은 member 담당과 정해 후속으로 맞춘다) 같은 이유로 `revokeAll`은 수락 트랜잭션이 커밋된 뒤에도 503을 돌려줄 수 있다. 같은 멱등 키로 다시 보내면 원래 작업이 돌아오므로 결과는 안전하고, 웹 단계(공개 DELETE)는 이 503을 "다시 시도"로 안내한다
       - 여러 회원 잠금: 지금 게이트는 한 번에 회원 한 명만 잡는다(같은 스레드에서 겹쳐 잡지 않음). 가족이 다른 회원의 원본 위치를 쓰는 요청처럼 요청자와 원본 소유자를 함께 잠가야 하는 호출처가 있으면, 회원 ID를 오름차순으로 정렬해 한 연결에서 차례로 잡고 역순으로 놓는 형태(`execute(Collection<Long> memberIds, action)`)를 더한다([경합 6](../diary/location-consent-revocation.md))
       - 풀 크기와 대기: `pg_try_advisory_lock`을 25ms마다 다시 묻는 동안 게이트 풀 연결 하나를 최대 5초 쥔다. 풀은 4개, 연결 대기는 1초라 한 회원의 요청이 몰리면 다른 회원의 위치 기능도 503이 될 수 있다. 다이어리 게이트와 같은 설정이고, 실제 호출처를 붙일 때 풀 크기나 대기 방식을 함께 본다
10. 관리자 가입 집계용 가입 완료 시각 — [#815](https://github.com/likelion-backendschool-9th/pawmento/issues/815) ([#751-R1](../admin/activation-metrics.md))
   - `member.signup_completion`(`COMPLETED`·`PENDING`·`UNKNOWN`)과 `signup_completed_at`. 동의와 함께 가입하면 가입 시각에 `COMPLETED`, 동의 없이 회원 행이 생기면 막기가 켜져 있을 때 `PENDING`(소셜 첫 가입·호환 경로)이고 꺼져 있을 때 가입 시각에 `COMPLETED`다. `PENDING`은 처음 필수 동의(`POST /me/consents`)를 마친 시각에 `COMPLETED`가 되고, 재동의는 시각을 바꾸지 않는다
   - 이 열이 생기기 전 회원은 `UNKNOWN`으로 생기고 `db/member-signup-completion.sql`이 판별 가능한 회원만 바꾼다. 회원 행과 동의 이력이 같은 시각이면 동의와 함께 가입한 회원이라 `COMPLETED`, `consent_version = 0`이면 `PENDING`, 나머지는 `UNKNOWN`으로 남아 집계에서 빠진다
   - 입력 포트 `ListSignupCompletionsUseCase.list([from, toExclusive))`는 `COMPLETED`인 완료 시각만 오름차순으로 돌려준다. 회원 id·개인정보는 주지 않고 권한 확인은 관리자 쪽이 한다
   - 확인: `SignupCompletionScenarioTest`(막기 꺼짐·범위, `[이관]` 옛 회원 채우기), `ConsentGateScenarioTest`의 #751-S1(막기 켜짐, 첫 필수 동의, 재동의)
## 정한 것
- 필수 동의는 서비스 이용약관, 개인정보 수집·이용, 만 14세 이상 확인 3개다. 위치정보 이용약관은 선택이고, 동의하지 않으면 위치 기능만 쓸 수 없다. 위치 기능을 처음 쓸 때 동의를 받는다. (12/3 결정, 고침 #506: 처음엔 위치정보도 필수였음)
- 위치정보 동의는 묶음 버전(`consent_version`)과 따로 `member.location_consent_version`에 둔다. 선택 항목이라 동의 전 막기(R3)에 쓰지 않고, 위치 기능만 이 값으로 막는다. 위치정보 이용약관이 바뀌면 이 값이 옛 버전인 회원은 위치 기능을 쓸 때 다시 동의한다.
- 위치 기능의 동의 확인(`requireConsent`)은 회원 행을 공유 잠금(`for share`)으로 읽고, 위치를 저장하는 트랜잭션 안에서 부른다. 철회는 회원 행을 배타 잠금으로 잡으므로 확인을 통과한 저장이 커밋될 때까지 기다리고, 철회가 먼저 커밋되면 뒤의 저장은 403이다. 잠금 순서는 회원 → 반려동물 → 산책 행이다. (12/4, #595 리뷰, #597 경합 2)
- 업로드한 사진·글은 회원이 요청한 AI 기능(지금은 엽서)을 위해 외부 AI 서비스에 보내 처리할 수 있다. AI 학습에는 쓰지 않는다. 이를 서비스 이용약관과 개인정보 수집·이용 동의에 적는다. (12/3 결정)
- 이메일 가입은 가입 요청에 동의를 함께 보낸다. 소셜은 지금처럼 첫 로그인에 회원을 만들고(#40), 동의하기 전에는 앱을 쓰지 못하게 막는다. (12/3 결정)
- 이미 가입한 회원은 다음에 앱을 쓸 때 동의 화면을 거친다. 약관이 바뀐 뒤와 같은 흐름이다. (12/3 결정)
- 약관 본문은 Claude가 초안을 쓰고 팀이 검토한다. (12/3 결정)
- `member.consent_version`은 `null`(이 기능 전에 가입했거나 동의 없이 이메일 가입한 회원), `0`(막기가 켜진 뒤 소셜로 막 가입해 동의 대기), `1` 이상(그 버전에 동의)이다. 지금 버전보다 작거나 `null`이면 막는다.
- 동의는 필수이고, 동의 전에는 앱을 쓸 수 없다. 다만 막는 곳은 가입 요청이 아니라 동의 전 막기(R3)다. 이메일 가입에 `consent`가 없으면 거절하지 않고 동의 버전 없이(`null`) 가입한다(S3). 새 가입 화면은 항상 동의를 함께 보내므로 사용자에게는 차이가 없고, 그 사이 기존 가입 화면과 다른 도메인 테스트가 깨지지 않는다. (12/3 결정)
- 동의 전 막기는 설정 `pawmento.member.consent-gate.enabled`(기본 false)로 켠다. 프론트엔드 동의 화면(작업 순서 5)이 개발 서버에 들어간 뒤 켠다. 켜기 전에는 동의하지 않은 회원도 지금처럼 앱을 쓴다. 하드 삭제 스케줄러(#155)와 같은 방식이다. (12/3 결정)
- 동의 버전은 묶음 하나(`version`)로 관리한다. 어떤 본문이든 바뀌면 묶음 버전을 올리고, 바뀐 항목의 버전도 올린다. 회원은 `member.consent_version` 하나로 막을지 판단해, 요청마다 동의 이력을 뒤지지 않는다. `member_consent`는 항목·버전·시각을 쌓기만 하는 이력이다.
- 동의 이력(`member_consent`)은 회원이 하드 삭제될 때 함께 지운다(#155-R6의 회원 삭제와 같은 트랜잭션).
- 동의 전 막기는 `global/security`의 필터(`ConsentGateFilter`)가 로그인·권한 확인 뒤에 한다. 필터는 회원 저장소를 모르므로 `ConsentStatusReader`로 묻고 member가 회원 행을 읽어 `Member.needsConsent()`로 답한다(`AuthVersionReader`와 같은 구조). 켜면 로그인한 요청마다 회원 조회가 하나 더 는다. (고침 #506: 3단계 구현)
- "동의하지 않음"으로 탈퇴한 회원은 하드 삭제 스케줄러(`pawmento.member.hard-delete.enabled`)가 켜져야 실제로 지워진다. 막기를 먼저 켜면 그때까지 보관이 끝난 탈퇴 회원으로 남는다(로그인·복구는 막힌다). (고침 #506: #532 리뷰)
- 동의하기는 회원 행을 잠그고 읽는다(`loadForConsent`). 그 사이 커밋된 탈퇴를 옛 상태로 덮지 않고, 이미 탈퇴했으면 저장하지 않는다. (고침 #506: #532 리뷰)
- 회원 응답의 `consentRequired`는 막기가 켜졌을 때만 true다. 켜기 전에 화면이 동의 화면으로 보내지 않게, 웹 계층(`MemberResponses`)이 설정을 함께 본다. 도메인의 판단(`Member.needsConsent()`)은 설정과 상관없다. (고침 #506: #532 리뷰)
- 탈퇴 확인 화면과 약관·개인정보 처리방침에 "탈퇴 후 30일이 지나면 가족 반려동물에 남긴 기록과 커뮤니티 글까지 모두 지워져요"를 넣는다([#511](https://github.com/likelion-backendschool-9th/pawmento/issues/511), 고침 #506: 12/3 — 기록을 남기던 #155 결정이 바뀜).

- 위치 동의 세대(`location_consent_revision`)는 약관 버전(`location_consent_version`)과 따로 둔다. 버전은 약관이 바뀔 때만 바뀌어 "철회 뒤 같은 버전에 다시 동의"를 구분하지 못하기 때문이다. 세대는 동의할 때마다 1 오르고 내려가지 않는다 (#774)

- 가입 완료는 가입할 때 확정해 저장한다. 막기 스위치는 그때그때 설정값이고 `consent_version`은 동의하면 덮어써져, 나중에는 가입 당시 동의가 조건이었는지 알 수 없기 때문이다 (#815, #751-R1)

## 가정
- 막지 않는 API는 S6의 목록이 전부다. 반려동물 등록 같은 첫 화면 API도 동의 뒤에만 쓴다.
- 동의 확인은 인증이 된 요청에서만 한다. 로그인하지 않은 요청은 지금처럼 401이다.
- 탈퇴 대기 회원은 로그인 단계에서 복구 안내로 가므로(#155-R3) 동의 확인까지 오지 않는다. 복구해도 동의 기록은 그대로다.

## 참고
- 소셜 첫 로그인 가입: [social-login.md](social-login.md) #40-S1
- 로그인 화면 다듬기의 범위 밖: [login-screen-polish.md](login-screen-polish.md)
- 탈퇴 후 기록 안내: [withdrawal.md](withdrawal.md) 정한 것
- 사진 위치 동의 문구: [map/photo-location.md](../map/photo-location.md)
- 토큰 세대 확인: `global/security/AuthVersionValidator.java`, `AuthVersionReader.java`
