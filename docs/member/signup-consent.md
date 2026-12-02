# 가입 약관·개인정보·위치정보 동의

관련 이슈: [#506](https://github.com/likelion-backendschool-9th/pawmento/issues/506)

## 한눈에
- 끝나면: 이메일로 가입할 때 필수 동의 4개(서비스 이용약관, 개인정보 수집·이용, 만 14세 이상, 위치정보 이용약관)에 체크해야 가입된다. 소셜로 처음 들어온 회원, 이미 가입해 있던 회원, 약관이 바뀐 뒤의 회원은 동의 화면을 거쳐야 앱을 쓸 수 있다. 회원마다 어떤 약관의 몇 번째 버전에 언제 동의했는지 남는다.
- 결정 필요: Q1(소셜로 처음 들어와 동의하지 않고 나갈 때 계정 처리), Q2(약관 본문을 둘 곳)
- 규모: 6단계

## 질문
- Q1: 소셜로 처음 들어온 회원(과 동의 없이 이메일 가입한 회원, S3)은 동의 전에 이미 회원 행(이메일·닉네임)이 생긴다. 이 회원이 동의 화면에서 "동의하지 않음"을 누르면 어떻게 할지. 제안: **이 기능 뒤에 소셜로 막 가입해 아직 동의하지 않은 회원만 30일 보관 없이 바로 지운다.** 동의하지 않은 사람의 개인정보를 남겨 두지 않기 위해서다. 이런 회원은 가입할 때 `consent_version`을 0으로 두어 구분한다. 이미 기록이 있을 수 있는 기존 회원(`null`)과 옛 버전에 동의한 회원은 동의하지 않으면 로그아웃만 하고, 계정을 지우려면 일반 탈퇴(#155)를 쓴다. 기존 회원을 바로 지우면 반려동물·다이어리까지 사라지기 때문이다. (답에 따라 #506-S10이 달라짐)
- Q2: 약관 본문을 어디에 둘지. 제안: **프론트엔드에 정적 페이지로 둔다**(`/terms/service`, `/terms/privacy`, `/terms/location`). 서버는 버전 번호만 안다. 본문이 바뀌면 프론트 페이지와 서버의 버전 번호를 같은 PR에서 함께 올린다. DB에 본문을 저장하면 운영자 화면까지 필요해져 범위가 커진다. (답에 따라 #506-S11과 작업 순서 6이 달라짐)

## 1. 동의 항목과 버전 (#506-R1)
서버는 지금 받아야 하는 동의 항목과 각 항목의 버전을 알려 준다. 로그인하지 않아도 볼 수 있다.

#506-S1 정상 [테스트]
- When  `GET /api/v1/consents/policy`를 부른다(로그인 없이)
- Then  200과 `version: 1`, `items`를 받는다
- Then  `items`는 `TERMS_OF_SERVICE`, `PRIVACY`, `AGE_14`, `LOCATION` 4개이고 모두 `required: true`다. 각 항목에 `version`과 본문 주소(`path`, 예: `/terms/location`)가 있다. `AGE_14`는 본문이 없어 `path: null`이다

## 2. 이메일 가입 때 동의 (#506-R2)
이메일 가입 요청에 동의 버전과 동의한 항목을 함께 보낸다. 필수 항목이 하나라도 빠지면 가입되지 않는다.

#506-S2 정상 [테스트]
- When  `POST /api/v1/auth/signup`에 기존 본문과 함께 `"consent": {"version": 1, "agreed": ["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}`를 보낸다
- Then  201로 가입된다
- Then  `member_consent`에 그 회원의 행이 4개 생긴다(항목, 항목 버전, 동의 시각)
- Then  `member.consent_version`이 1이다. 이어서 로그인하면 동의 화면 없이 `GET /api/v1/diaries?petId=…`처럼 다른 API를 바로 쓸 수 있다

#506-S3 필수 누락 [테스트]
- When  `agreed`에서 `LOCATION`을 뺀다
- Then  400과 `code: "VALIDATION"`, "필수 약관에 모두 동의해 주세요." 문구를 받는다
- Then  `member`·`member_consent`에 행이 생기지 않는다
- When  `consent`를 아예 보내지 않는다(이 기능 전의 화면)
- Then  201로 가입되지만 `member.consent_version`은 0(동의 대기)이고 `member_consent`에 행이 없다. 소셜 첫 가입(S5)과 같이 동의 화면을 거쳐야 앱을 쓴다 (고침 #506: 12/3 — 기존 가입 화면과 다른 도메인 테스트가 깨지지 않게 400 대신 동의 대기)

#506-S4 옛 버전 [테스트]
- Given 서버의 동의 버전이 2로 올라갔다
- When  화면이 예전에 받은 `version: 1`로 가입을 보낸다
- Then  409와 `code: "CONSENT_OUTDATED"`, "약관이 바뀌었습니다. 다시 확인해 주세요." 문구를 받고 가입되지 않는다

## 3. 동의 전에는 막기 (#506-R3)
로그인은 됐지만 지금 버전에 동의하지 않은 회원은 정해진 몇 개 API 말고는 쓸 수 없다. 소셜로 처음 들어온 회원, 동의 없이 이메일 가입한 회원(S3), 이미 가입해 있던 회원, 약관이 바뀐 뒤의 회원이 모두 여기에 해당한다. 막기는 설정 `pawmento.member.consent-gate.enabled`로 켜고, 기본은 꺼져 있다. 아래 시나리오는 켠 상태다. (고침 #506: 12/3 — 프론트 동의 화면 전에 켜면 모두 막힘)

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
- Then  그 회원도 S5와 같이 막힌다

## 4. 동의하기 (#506-R4)
막힌 회원은 동의 화면에서 지금 버전에 동의하고 바로 앱을 쓴다.

#506-S9 정상 [테스트]
- Given S5의 회원
- When  `POST /api/v1/members/me/consents`에 `{"version": 1, "agreed": [필수 4개]}`를 보낸다
- Then  204를 받고 `member.consent_version`이 1이 되며 `member_consent`에 행 4개가 더해진다
- Then  다시 로그인하지 않아도 같은 쿠키로 다른 API가 된다
- 필수 누락은 S3, 옛 버전은 S4와 같은 응답이다

#506-S10 동의하지 않음 (Q1) [테스트]
- Given S5의 회원(`consent_version: 0`)
- When  `POST /api/v1/members/me/consents/decline`을 부른다
- Then  204와 쿠키 삭제를 받고, 그 회원의 `member`·`social_account` 행이 바로 지워진다
- Given 기존 회원(S7, `null`)이거나 옛 버전에 동의한 회원(S8)
- Then  같은 요청은 쿠키만 지우고 회원과 기록은 그대로다

## 5. 화면 (#506-R5)
가입 화면과 동의 화면에 같은 동의 목록을 보인다.

#506-S11 가입 화면 [직접]
- When  이메일 가입 화면을 연다
- Then  "전체 동의"와 필수 4개 체크박스가 보인다. 각 항목 옆 "보기"를 누르면 본문이 새 화면으로 열린다(Q2)
- Then  4개를 모두 체크해야 가입 버튼이 눌린다. "전체 동의"는 4개를 한 번에 켜고 끈다

#506-S12 동의 화면으로 보내기 [직접]
- When  소셜 첫 로그인을 마치거나, 어떤 API든 403 `CONSENT_REQUIRED`를 받는다
- Then  화면이 `/consent`로 간다. S11과 같은 목록과 "동의하고 시작하기", "동의하지 않음"이 보인다
- Then  동의하면 원래 가려던 화면(없으면 홈)으로 간다. "동의하지 않음"은 Q1의 안내를 보인 뒤 로그인 화면으로 간다

## 범위 밖
- 마케팅 정보 수신 같은 선택 동의: 보낼 일이 생기면 항목을 더한다
- 만 14세 미만 가입과 법정대리인 동의: 만 14세 이상만 가입하게 한다
- 동의 철회 화면(마이페이지): 마이페이지 햄버거 메뉴 이슈에서 다룬다. 필수 동의를 철회하는 것은 탈퇴와 같다
- 위치정보 이용·제공사실 확인자료 자동 기록, 위치기반서비스사업 신고 등 법적 절차: 출시 전에 팀이 확인한다. 이 문서의 약관 초안은 법률 검토를 대신하지 않는다
- 사진별 위치 사용 동의(media, #33-S13): 그대로 둔다. 가입 동의와 별개로 사진마다 받는다

## 작업 순서
1. 문서와 약관 초안 — 이 문서, [서비스 이용약관](../legal/service-terms.md)·[개인정보 수집·이용 동의](../legal/privacy-consent.md)·[위치정보 이용약관](../legal/location-terms.md) 초안
2. 동의 정책과 저장, 이메일 가입 — S1~S4
   - 파일: `member/domain`의 `ConsentItem`(enum)·`ConsentPolicy`(현재 버전과 항목 버전), 새 테이블 `member_consent`, `member.consent_version` 컬럼, `SignUpMemberRequest`의 `consent`, `SignUpMemberService`, 새 `ConsentController`(`GET /consents/policy`), `PublicEndpoints`, `ErrorCode`에 `CONSENT_OUTDATED`
   - 확인: `./gradlew test --tests '*SignUpConsentScenarioTest'`
3. 동의 전 막기와 동의하기 — S5~S10
   - 파일: `global/security`의 동의 확인 필터(인증 뒤, 막지 않는 API 목록, 설정으로 켜고 끔), 회원의 `consent_version`을 읽는 포트(기존 `AuthVersionReader`처럼 한 번의 조회), `MemberResponse`의 `consentRequired`, `SocialLoginMemberService`(새 소셜 회원은 `consent_version` 0), 새 `AgreeConsentUseCase`·`DeclineConsentUseCase`, `ErrorCode`에 `CONSENT_REQUIRED`
   - 확인: `./gradlew test --tests '*ConsentGateScenarioTest'`
4. 가입 화면 체크박스 — S11
   - 파일: `frontend/app/(auth)/sign-up`, 동의 목록 컴포넌트
5. 동의 화면과 403 처리 — S12
   - 파일: 새 `/consent` 화면, API 클라이언트의 403 `CONSENT_REQUIRED` 처리, 소셜 콜백 뒤 이동
   - 이 단계가 개발 서버에 들어간 뒤 `pawmento.member.consent-gate.enabled`를 켠다(배포 설정)
6. 약관 본문 페이지 — S11의 "보기"
   - 파일: `/terms/service`, `/terms/privacy`, `/terms/location` 정적 페이지(Q2). 내용은 1단계 초안을 팀이 확정한 것
   - 개인정보 처리방침(누구나 보는 공개 문서) 초안과 `/privacy-policy` 페이지도 이 단계에서 더한다

## 정한 것
- 필수 동의는 서비스 이용약관, 개인정보 수집·이용, 만 14세 이상 확인, 위치정보 이용약관 4개다. 선택 동의는 두지 않는다. (12/3 결정)
- 이메일 가입은 가입 요청에 동의를 함께 보낸다. 소셜은 지금처럼 첫 로그인에 회원을 만들고(#40), 동의하기 전에는 앱을 쓰지 못하게 막는다. (12/3 결정)
- 이미 가입한 회원은 다음에 앱을 쓸 때 동의 화면을 거친다. 약관이 바뀐 뒤와 같은 흐름이다. (12/3 결정)
- 약관 본문은 Claude가 초안을 쓰고 팀이 검토한다. (12/3 결정)
- `member.consent_version`은 `null`(이 기능 전에 가입한 회원), `0`(소셜로 막 가입했거나 동의 없이 이메일 가입해 동의 대기), `1` 이상(그 버전에 동의)이다. 지금 버전보다 작거나 `null`이면 막는다.
- 동의는 필수이고, 동의 전에는 앱을 쓸 수 없다. 다만 막는 곳은 가입 요청이 아니라 동의 전 막기(R3)다. 이메일 가입에 `consent`가 없으면 거절하지 않고 동의 대기로 가입한다(S3). 새 가입 화면은 항상 동의를 함께 보내므로 사용자에게는 차이가 없고, 그 사이 기존 가입 화면과 다른 도메인 테스트가 깨지지 않는다. (12/3 결정)
- 동의 전 막기는 설정 `pawmento.member.consent-gate.enabled`(기본 false)로 켠다. 프론트엔드 동의 화면(작업 순서 5)이 개발 서버에 들어간 뒤 켠다. 켜기 전에는 동의하지 않은 회원도 지금처럼 앱을 쓴다. 하드 삭제 스케줄러(#155)와 같은 방식이다. (12/3 결정)
- 동의 버전은 묶음 하나(`version`)로 관리한다. 어떤 본문이든 바뀌면 묶음 버전을 올리고, 바뀐 항목의 버전도 올린다. 회원은 `member.consent_version` 하나로 막을지 판단해, 요청마다 동의 이력을 뒤지지 않는다. `member_consent`는 항목·버전·시각을 쌓기만 하는 이력이다.
- 동의 이력(`member_consent`)은 회원이 하드 삭제될 때 함께 지운다(#155-R6의 회원 삭제와 같은 트랜잭션).
- 탈퇴 확인 화면과 약관·개인정보 처리방침에 "가족 반려동물에 남긴 다이어리·질문 답변은 지워지지 않고 작성자가 '탈퇴한 회원'으로 표시돼요"를 넣는다([회원 탈퇴](withdrawal.md) 정한 것).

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
