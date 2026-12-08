# member

회원과 인증에서 정한 것, 다른 도메인이 인증을 쓰는 방법, 아직 정하지 않은 것을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#14](https://github.com/likelion-backendschool-9th/pawmento/issues/14) | 인증 기반: 가입, 로그인, 로그아웃, 내 정보 조회, 현재 회원 id 꺼내기 | [auth-base.md](auth-base.md) |
| [#40](https://github.com/likelion-backendschool-9th/pawmento/issues/40) | 소셜 로그인: 구글·카카오·네이버 | [social-login.md](social-login.md) |
| [#339](https://github.com/likelion-backendschool-9th/pawmento/issues/339) | 소셜 로그인 화면: 인가 요청 시작, 콜백에서 state 확인 뒤 로그인 | [social-login-screen.md](social-login-screen.md) |
| [#109](https://github.com/likelion-backendschool-9th/pawmento/issues/109) | 소셜 계정 연결·해제와 저장 구조 분리 | [social-account-link.md](social-account-link.md) |
| [#137](https://github.com/likelion-backendschool-9th/pawmento/issues/137) | 회원 계정 태그: 숫자 4자리, 닉네임 변경 시 새로 발급 | [account-tag.md](account-tag.md) |
| [#155](https://github.com/likelion-backendschool-9th/pawmento/issues/155) | 회원 탈퇴: 30일 보관·복구·하드 삭제 | [withdrawal.md](withdrawal.md) |
| [#701](https://github.com/likelion-backendschool-9th/pawmento/issues/701) | 회원 탈퇴 화면: 첫 시작 화면·내 정보의 탈퇴 창, 본인 확인, 복구 | [withdrawal-screen.md](withdrawal-screen.md) |
| [#506](https://github.com/likelion-backendschool-9th/pawmento/issues/506) | 가입 약관·개인정보·위치정보 동의, 동의 전 막기, 약관 개정 시 재동의 | [signup-consent.md](signup-consent.md) |
| [#828](https://github.com/likelion-backendschool-9th/pawmento/issues/828) | 메일로 받는 위치정보 동의 철회: 철회 요청 메일 양식, 운영자 철회 API, 처리 절차 | [location-withdrawal-by-mail.md](location-withdrawal-by-mail.md) |

## 도메인 담당이 쓰는 방법

### 현재 회원 id 꺼내기

컨트롤러 메서드의 `Long` 파라미터에 `@LoginMember`를 붙인다. 지금 로그인한 회원의 id가 들어온다.

```java
import com.pawmento.global.security.LoginMember;

// 실제 경로는 GET /api/v1/pets. /api/v1은 WebConfig가 붙인다
@GetMapping("/pets")
List<PetResponse> myPets(@LoginMember Long memberId) {
    return petUseCase.findByOwner(memberId);
}
```

- 서비스(애플리케이션 계층)에는 이 id만 넘긴다. 서비스에서 `SecurityContextHolder` 같은 Spring Security 코드를 직접 쓰지 않는다.
- 로그인 여부는 따로 검사하지 않아도 된다. 공개 경로가 아닌 모든 경로는 로그인하지 않으면 컨트롤러에 닿기 전에 401로 끝난다.
- 테스트에서는 가입·로그인 API를 불러 받은 쿠키를 요청에 붙인다. [`AuthScenarioTest`](../../backend/src/test/java/com/pawmento/member/AuthScenarioTest.java)의 `#14-S1`을 참고한다.

### 소유자 확인은 각 도메인이 한다

인증은 "누가 로그인했는가"까지만 알려 준다. "이 반려동물·일기가 그 회원의 것인가"는 각 도메인이 확인한다. 조회·수정·삭제에서 `memberId`와 대상의 소유자를 비교하고, 다르면 403으로 응답한다. (#14)

가족 공유(반려동물 ↔ 구성원 권한)가 들어오면 이 확인이 "소유자인가"에서 "권한이 있는 구성원인가"로 바뀐다. 확인하는 코드를 도메인마다 한곳에 모아 두면 그때 고치기 쉽다.

### 관리자 회원 기본 조회 포트 (#883)
관리자 회원 조회(#665, [계획](../admin/member-lookup.md#member-조회-포트))는 member 입력 포트 `FindMemberForAdminUseCase.find(FindMemberForAdminQuery)`를 부른다. 가입 집계 포트(#815)와 같은 방식이다.
- 입력: `memberId` 또는 (`nickname`, `tag`) 중 하나. 둘 다 주거나 둘 다 비우면 `IllegalArgumentException`(형식 검증은 관리자 컨트롤러가 먼저 한다). 닉네임·태그는 받은 그대로 찾는다.
- 결과: `AdminMemberResult(memberId, nickname, tag, createdAt, status)`. `status`는 `ACTIVE`·`WITHDRAWN`이고 이메일·역할은 없다.
- 대상: 탈퇴하지 않았거나 보관 기한(탈퇴 시각 + 30일) 안인 회원. 기한이 지난 회원은 하드 삭제 전이라도 비어 있고, 동의 거절 탈퇴는 탈퇴 시각이 지금−30일이라 처음부터 빠진다. 권한은 보지 않는다(관리자 쪽이 지금 ADMIN 역할을 확인).
- 확인: `FindMemberForAdminTest`의 #665-S2 [경계]. 시계를 고정하고 기한 1분 전 탈퇴(찾음)와 정확히 30일 전 동의 거절 탈퇴(빠짐)로 직전·직후를 함께 본다

### 관리자 전체 회원 목록 포트 (#959)
관리자 전체 회원 목록(#748-R4, [계획](../admin/member-pets-reports.md#748-r4-전체-회원-목록-api))은 member 입력 포트 `ListMembersForAdminUseCase.list(ListMembersForAdminQuery)`를 부른다. 한 명 찾기 포트(#883)와 같은 방식이다.
- 입력: `beforeMemberId`(없으면 첫 페이지, 있으면 1 이상)와 `size`(1~50). 범위를 벗어나면 `IllegalArgumentException`(형식 검증은 관리자 컨트롤러가 먼저 한다).
- 결과: `AdminMemberPage(members, hasMore)`. 항목은 `AdminMemberResult`(한 명 찾기와 같은 모양)이고, `hasMore`는 마지막 항목 뒤에 더 있는지다.
- 대상과 정렬: 한 명 찾기와 같은 대상(탈퇴하지 않았거나 보관 기한 안)을 `memberId` 내림차순으로, `memberId < beforeMemberId`부터 준다. 보관 기한은 쿼리 조건(탈퇴 시각이 지금−`Member.RETENTION`보다 뒤)으로 걸러 페이지가 덜 차지 않는다. 권한은 보지 않는다.
- 서비스: `ListMembersForAdminService`가 커서가 없으면 `Long.MAX_VALUE`로 바꾸고, size보다 한 명 더 읽어 `hasMore`를 정한다. 기준 시각은 `Clock` 지금 − `Member.RETENTION`.
- 나눠 올렸다: ① 입력 포트 계약(#977) ② 조회 쿼리와 출력 포트(#978) ③ 서비스 연결
- 확인: `RetainedMembersQueryTest`의 #959-S1·S3 [경계], `ListMembersForAdminTest`의 #959-S1·S2

### 공개 경로

아래 경로만 로그인 없이 부를 수 있다. 나머지는 모두 로그인이 필요하다. 새 경로를 공개하려면 [`PublicEndpoints`](../../backend/src/main/java/com/pawmento/global/security/PublicEndpoints.java)와 이 표를 함께 고친다. (#14)

`PublicEndpoints`에는 `ApiPaths.V1`을 붙인 전체 경로를 쓴다. Spring Security는 컨트롤러 접두어가 붙기 전의 실제 요청 경로를 보기 때문이다. (#22)

| 경로 | 용도 |
| --- | --- |
| `POST /api/v1/auth/signup`, `POST /api/v1/auth/login`, `POST /api/v1/auth/oauth/{provider}`, `POST /api/v1/auth/logout` | 가입, 로그인, 소셜 로그인, 로그아웃 |
| `POST /api/v1/auth/email-verifications`, `POST /api/v1/auth/email-verifications/confirm` | 가입 인증번호 보내기·확인. 가입 전에 부르므로 쿠키의 토큰을 읽지 않는다 (#279) |
| `POST /api/v1/auth/password-reset` | 비밀번호 재설정·설정. 비밀번호를 잊은 회원이 부르므로 쿠키의 토큰을 읽지 않는다 (#280) |
| `GET /api/v1/consents/policy` | 가입·동의 화면이 보여 줄 동의 항목과 버전. 쿠키의 토큰을 읽지 않는다 (#506-S1) |
| `GET /v3/api-docs/**`, `GET /swagger-ui/**`, `GET /swagger-ui.html` | API 문서 (Springdoc 기본 경로. 도구는 백엔드 구조 작업에서 더한다) |

### API

| 요청 | 본문 | 성공 응답 |
| --- | --- | --- |
| `POST /api/v1/auth/signup` | `email`, `password`(8~72자), `nickname`(1~20자), `consent`(선택: `version`, `agreed` 항목 이름 목록) | 201, 회원 정보. `consent`를 보내면 필수 3개(`TERMS_OF_SERVICE`, `PRIVACY`, `AGE_14`)가 모두 있어야 하고 `LOCATION`은 선택이다. 보내지 않으면 동의 버전 없이(기존 회원과 같게) 가입된다 (#506-S2·S3) |
| `POST /api/v1/auth/login` | `email`, `password` | 200, 회원 정보. 토큰은 `ACCESS_TOKEN` 쿠키로 내린다 |
| `POST /api/v1/auth/oauth/{provider}` | `code`, `redirectUri`, `state`(선택). `provider`는 `google`·`kakao` | 200, 회원 정보. 처음이면 가입도 함께 된다. 토큰은 `ACCESS_TOKEN` 쿠키로 내린다 |
| `POST /api/v1/auth/logout` | 없음. `Content-Type: application/json` 헤더는 필요하다 | 204, 쿠키 삭제 |
| `POST /api/v1/auth/email-verifications` | `email`,`purpose`(`SIGNUP`, `PASSWORD_RESET`) | 202, `email`·`expiresAt`·`retryAfter`·`expiresInSeconds`·`retryAfterSeconds`. 번호는 메일로만 간다. `PASSWORD_RESET`은 가입 여부와 상관없이 같은 202이고 가입된 이메일에만 메일이 간다 (#279, #280) |
| `POST /api/v1/auth/email-verifications/confirm` | `email`, `purpose`(`SIGNUP`, `PASSWORD_RESET`), `code` | 200, `verificationToken`·`expiresAt`·`expiresInSeconds`. 실패는 이유를 구별하지 않고 400 (#279, #280) |
| `POST /api/v1/auth/password-reset` | `email`, `verificationToken`, `newPassword`(8~72자) | 204. 토큰이 맞지 않으면 400 "이메일 인증을 다시 해 주세요." 로그인 상태로 만들지 않는다 (#280) |
| `GET /api/v1/members/me` | 없음 | 200, 회원 정보 |
| `GET /api/v1/members/me/social-accounts` | 없음 | 200, `hasPassword`·`socialAccounts`(`provider`·`linkedAt`, 연결한 순서). 제공자 사용자 id는 주지 않는다. `hasPassword`가 false이고 연결이 하나뿐이면 화면이 다른 로그인 방법을 연결해 두라고 안내한다 (#109-S5) |
| `POST /api/v1/members/me/social-accounts/{provider}/link-state` | 없음. `Content-Type: application/json` 헤더는 필요하다 | 200, `state`. 브라우저 확인값은 `SOCIAL_LINK` 쿠키(HttpOnly, 연결 경로, 10분)로만 준다. 같은 브라우저에서 다시 시작하면 이전 연결 요청은 무효다. 모르는 제공자 400 (#109-R4) |
| `POST /api/v1/members/me/social-accounts/{provider}` | `code`, `state`, `redirectUri` (+ `SOCIAL_LINK` 쿠키) | 200, 로그인 방법 목록(`GET …/social-accounts`와 같음). 연결 요청이 맞지 않으면 403이고 제공자를 부르지 않는다. 제공자 거절 401, 다른 회원의 계정이거나 같은 제공자의 다른 계정이 있으면 409, 같은 계정 다시 연결은 200 (#109-R4) |
| `DELETE /api/v1/members/me/social-accounts/{provider}` | 없음. `Content-Type: application/json` 헤더는 필요하다 | 204. 떼면 로그인 방법(비밀번호·소셜 계정)이 하나도 남지 않으면 409. 연결되지 않은 제공자도 204다. 동시 해제는 회원 행 잠금으로 줄을 선다 (#109-R5) |
| `POST /api/v1/members/me/consents` | `version`, `agreed`(항목 이름 목록) | 204. 가입 때와 같은 규칙(필수 누락 400, 옛 버전 409)으로 지금 버전에 동의한다 (#506-S9) |
| `POST /api/v1/members/me/consents/decline` | 없음. `Content-Type: application/json` 헤더는 필요하다 | 204, 쿠키 삭제. 막기가 켜진 뒤 소셜로 막 가입한 회원(`consent_version` 0)은 보관 없이 탈퇴되어 다음 하드 삭제에서 지워진다 (#506-S10) |
| `GET /api/v1/consents/policy` | 없음 | 200, `version`과 `items`(`item`, `version`, `required`, `path`). 로그인 없이 부른다 (#506-S1) |
| `POST /api/v1/members/me/consents/location` | `version`: 정책(`GET /consents/policy`)의 `LOCATION` **항목 버전**(묶음 `version`이 아님) | 204. 위치 동의 버전을 적고 `member_consent`에 `LOCATION` 이력을 남긴다. 옛 버전이면 409 `CONSENT_OUTDATED`, 버전이 없으면 400 (#506-S14) |
| `DELETE /api/v1/members/me/consents/location` | 없음 | 204. 위치 동의 버전만 지우고 동의 이력은 남긴다. 그 뒤 위치 기능은 403이다. 저장된 위치의 파기와 202/204 완료 계약은 [#597](../diary/location-consent-revocation.md)에서 연결한다 (#506-S16) |
| `POST /api/v1/admin/location-consent-revocations` | `email`(가입 이메일), `eraseStoredLocations`, `requestId`(UUID) | 200, `memberId`·`revocationId`·`revocationStatus`. 관리자만 부르고 지금 역할로 다시 확인한다(아니면 403). 메일로 받은 위치정보 동의 철회를 처리하고, 저장 위치 삭제까지 요청하면 전체 철회 작업을 만든다. 없거나 탈퇴한 회원은 404 ([location-withdrawal-by-mail.md](location-withdrawal-by-mail.md), #828) |

회원 정보는 `{ "id": 1, "email": "…", "nickname": "…", "tag": "0001", "role": "USER", "consentRequired": false, "locationConsentRequired": true, "hasPassword": true }`이다. `consentRequired`가 true면 화면은 동의 화면으로 보낸다. 막기(`pawmento.member.consent-gate.enabled`)가 꺼져 있으면 항상 false다 (#506-S5). `locationConsentRequired`는 지금 버전 위치정보 이용약관에 동의하지 않았으면(없음·옛 버전) true이고, 막기 설정과 상관없이 그대로 보낸다. 화면은 위치 기능에 들어갈 때 이 값으로 동의 시트를 띄운다 (#506-S13). `hasPassword`는 비밀번호가 있으면 true, 소셜로만 가입했으면 false다. 탈퇴 창은 이 값으로 비밀번호와 가입 이메일 중 어느 칸으로 본인을 확인할지 고른다 ([회원 탈퇴 화면](withdrawal-screen.md), #701-S3). 가입은 로그인 상태를 만들지 않는다. 가입한 뒤 로그인을 부른다.

에러 응답은 `{ "code": "…", "message": "…" }`이다.

| 상태 | code | 경우 |
| --- | --- | --- |
| 400 | `VALIDATION` | 입력값이 규칙에 맞지 않음(여러 항목이 틀리면 본문에 선언된 순서로 가장 앞 항목의 이유), 본문이 JSON 형식이 아님 |
| 401 | `UNAUTHORIZED` | 로그인하지 않음, 토큰 만료·위조, 이메일 또는 비밀번호가 틀림 |
| 403 | `FORBIDDEN` | 로그인했지만 권한이 없음. 역할로 막는 경로는 아직 없다 |
| 403 | `PET_REQUIRED` | 접근 가능한 반려동물이 없어 커뮤니티를 쓸 수 없음 (#790) |
| 403 | `CONSENT_REQUIRED` | 로그인했지만 지금 버전 약관에 동의하지 않음. 설정 `pawmento.member.consent-gate.enabled`를 켰을 때만 나온다. 내 정보·동의하기·동의하지 않음·탈퇴는 막지 않는다 (#506-S5·S6) |
| 403 | `LOCATION_CONSENT_REQUIRED` | 위치정보 이용약관에 동의하지 않았는데 위치 기능(산책·다이어리 위치·사진 위치)을 씀. 다른 도메인이 `CheckLocationConsentUseCase`로 묻는다. 지금은 산책 시작·좌표 보내기(`POST /maps/walks`, `/maps/walks/{walkId}/points`)에서 나온다. 산책은 설정 `pawmento.location.consent-gate.enabled`(위치 기능 전체가 같이 읽음, 고침 #678: 이전 이름 `pawmento.map.walk-location-consent.enabled`)가 켜졌을 때만 막는다(기본 꺼짐). 화면은 위치정보 동의 시트를 띄운다 (#506-S15) |
| 404 | `NOT_FOUND` | 회원을 찾을 수 없음 |
| 409 | `CONFLICT` | 이미 가입된 이메일 |
| 409 | `CONSENT_OUTDATED` | 가입·동의하기 때 보낸 동의 버전이 지금 묶음 버전과 다르거나, 위치정보 동의 때 보낸 버전이 지금 `LOCATION` 항목 버전과 다름. 화면은 정책을 다시 불러와 다시 동의받는다 (#506-S4·S14) |

## 정한 것

- 인증 방식은 JWT다. 서버가 로그인 상태를 저장하지 않아, 재배포로 서버가 다시 떠도 로그인이 유지된다(`develop`에 머지할 때마다 개발 서버가 다시 뜬다). (#14)
- 토큰은 응답 본문이 아니라 `HttpOnly` 쿠키(`ACCESS_TOKEN`)로만 내린다. 자바스크립트가 토큰을 읽을 수 없어 XSS로 토큰이 새지 않는다. 프론트엔드는 토큰을 저장하거나 헤더에 싣지 않고, 요청에 쿠키가 실리게만 하면 된다. (#14)
- 쿠키는 `SameSite=Lax`다. 다른 사이트가 보낸 POST·PUT·DELETE 요청에는 쿠키가 붙지 않으므로 CSRF 토큰을 따로 쓰지 않는다. 전제는 두 가지이고 모든 도메인이 지킨다. (#14)
  - **GET 요청은 데이터를 바꾸지 않는다.** 링크를 눌러 들어오는 GET에는 쿠키가 붙는다.
  - **데이터를 바꾸는 요청은 JSON으로 받는다(`Content-Type: application/json`).** 브라우저의 폼은 JSON을 보낼 수 없어, 다른 사이트의 폼으로는 이 요청을 만들 수 없다. 본문이 없는 요청도 마찬가지다. 로그아웃은 본문이 없지만 이 헤더를 요구한다. `SameSite`는 요청에 쿠키가 붙는 것만 막고 응답이 쿠키를 지우는 것은 막지 못해, 헤더를 요구하지 않으면 다른 사이트의 폼으로 사용자를 강제로 로그아웃시킬 수 있다. 파일 업로드처럼 `multipart/form-data`를 받는 API를 만들 때는 [아직 정하지 않은 것](#아직-정하지-않은-것)의 CSRF 항목을 먼저 정한다.
- 쿠키의 `Secure`는 요청이 HTTPS일 때 붙는다. 로컬(HTTP)에서는 붙지 않는다. 개발 서버는 nginx 뒤에 있어, 백엔드가 forwarded 헤더를 믿도록 설정해야 HTTPS로 인식한다. 개발 서버는 `compose.prod.yaml`에서 `SERVER_FORWARD_HEADERS_STRATEGY: native`로 켠다. (#14, #10)
- 토큰에는 회원 id(`sub`)와 역할(`role`)만 담는다. 토큰은 누구나 내용을 읽을 수 있어 이메일 같은 개인정보는 넣지 않는다. 유효 시간은 1시간이다(`pawmento.auth.access-token-ttl`). (#14) 발급 5분이 지난 토큰으로 요청하면 새 토큰으로 쿠키를 바꿔, 쓰는 동안에는 끊기지 않고 마지막 요청 뒤 55~60분 동안 요청이 없을 때만 끊긴다. 관리자 토큰은 연장하지 않는다. (#898)
- 서명 키는 환경 변수 `JWT_SECRET`으로만 받고 저장소에 두지 않는다. 32바이트 이상이어야 하고, 짧으면 서버가 시작하지 않는다. 비어 있으면 시작할 때 임시 키를 만든다. 로컬에서는 설정 없이 실행되지만 재시작하면 로그인이 풀린다. 고정된 기본 키를 두지 않는 이유는, 설정이 빠진 서버가 저장소에 공개된 키로 토큰을 서명하게 되기 때문이다. 개발 서버는 `compose.prod.yaml`이 서버 `.env`의 `JWT_SECRET`을 필수로 받는다. (#14, #10)
- 로그아웃은 쿠키를 지운다. 서버가 토큰을 저장하지 않으므로 이미 발급된 토큰 자체는 만료 시간까지 유효하다. (#14) 연장(#898)이 생겨, 쿠키 밖으로 새어 나간 토큰도 계속 쓰이면 만료되지 않는다. 쿠키가 HttpOnly라 자바스크립트로는 읽을 수 없다. 로그아웃 직전에 보낸 요청의 응답이 로그아웃 응답보다 늦게 오면, 그 응답의 연장 쿠키가 지운 쿠키를 다시 채울 수 있다. 로그아웃은 세대를 올리지 않아 그 토큰이 유효하다. 드문 경우라 막지 않는다(탈퇴는 세대가 올라 해당 없음). (#903 리뷰)
- 만료된 쿠키가 남아 있어도 다시 로그인할 수 있도록, 가입·로그인·로그아웃 경로에서는 쿠키의 토큰을 읽지 않는다. (#14)
- 비밀번호는 BCrypt 해시로만 저장한다. BCrypt는 72바이트까지만 쓰므로 가입할 때 72자와 72바이트를 함께 검사한다(한글은 한 글자가 3바이트다). 둘 다 `password` 필드의 검증이다. (#14)
- 이메일은 앞뒤 공백을 지우고 소문자로 바꿔 저장·조회한다. 대소문자만 다른 이메일로 두 번 가입할 수 없다. (#14)
- 로그인 실패는 이메일이 없는 경우와 비밀번호가 틀린 경우에 같은 응답을 준다. 가입된 이메일인지 알려 주지 않기 위해서다. (#14)
- 가입 검증 규칙과 회원 응답 모양은 프론트엔드 데모(#12)에 맞췄다. (#14)
- 패키지는 `member/`(`domain`, `application`, `adapter`)와 여러 도메인이 함께 쓰는 `global/security`, `global/error`로 나눴다. 애플리케이션 계층은 출력 포트(`SaveMemberPort`, `LoadMemberPort`, `HashPasswordPort`, `IssueTokenPort` 등)만 알고 JPA·BCrypt·JWT 구현은 어댑터에 있다. (#14)

## 데이터 구조 요약

`member` 테이블

| 컬럼 | 설명 |
| --- | --- |
| `id` | 회원 id. 자동 증가 |
| `email` | 로그인 이메일. 소문자로 저장, 유니크(`uk_member_email`) |
| `password_hash` | BCrypt 해시 |
| `nickname` | 20자 이내 |
| `role` | `USER`, `ADMIN`. 가입하면 `USER` |
| `created_at` | 가입 시각 |
| `consent_version` | 동의한 약관 묶음 버전. `null`이면 동의 기록이 없는 회원(이 기능 전 가입, 동의 없이 이메일 가입). `0`은 막기가 켜진 뒤 소셜로 막 가입한 동의 대기 회원에만 쓴다 (#506) |
| `location_consent_version` | 위치정보 이용약관에 동의한 버전. 동의하지 않았으면 `null` (#506-R6) |

`member_consent` 테이블 (#506)

동의 이력이다. 동의할 때마다 항목별로 한 줄씩 더하고 고치지 않는다. 회원을 하드 삭제할 때 함께 지운다.

| 컬럼 | 설명 |
| --- | --- |
| `id` | 자동 증가 |
| `member_id` | 회원 id. 인덱스 `idx_member_consent_member` |
| `item` | `TERMS_OF_SERVICE`, `PRIVACY`, `AGE_14`, `LOCATION` |
| `item_version` | 동의한 그 항목의 버전 |
| `agreed_at` | 동의 시각 |

로그인에 필요한 최소 필드만 둔다. 프로필 사진 같은 나머지 필드는 스프린트 1의 member 설계에서 더한다.

## 아직 정하지 않은 것

- **API 응답·에러 형식, 패키지 구조**: 백엔드 구조 작업에서 정한다. 지금의 에러 형식(`code`, `message`)과 패키지 배치는 임시이고, 정해지면 맞춘다.
- **스키마 관리**: 테이블이 만들어지도록 `ddl-auto: update`를 임시로 켰다. 데이터를 지우지는 않지만 컬럼 이름 변경·삭제는 반영하지 못한다. `ddl-auto`를 계속 쓸지 Flyway 같은 마이그레이션 도구를 쓸지 백엔드 구조 작업에서 정한다.
- **파일 업로드 API의 CSRF**: `SameSite`는 사이트(등록 도메인) 단위로 판단한다. 개발 서버는 다른 팀과 함께 쓰는 공용 서버라, 다른 팀의 주소가 같은 도메인의 하위 주소면 그쪽에서 보낸 요청에도 쿠키가 붙는다. JSON 요청은 브라우저가 막지만 폼으로 보낼 수 있는 `multipart/form-data` 요청은 막지 못한다. 사진 업로드 API를 만들기 전에 CSRF 토큰이나 출처(Origin) 검사를 더할지 정한다.
- **로그인 시도 제한**: 같은 계정·IP에서 로그인 실패가 반복될 때 막는 장치가 없다. 외부 테스터를 받기 전에 정한다.
- **refresh 토큰**: 두지 않는다. 대신 쓰는 동안 액세스 토큰을 연장한다(#898). 마지막 요청 뒤 55~60분 동안 요청이 없으면 다시 로그인한다. 로그아웃한 토큰을 바로 막는 방법은 아직 정하지 않았다. 연장 기준이 5분이라 발급 5분이 지난 토큰의 요청은 거의 모두 연장 쿠키를 실어, 로그아웃과 겹친 응답이 쿠키를 다시 채우는 경우가 드물지 않을 수 있다. refresh 토큰이나 로그아웃 때 세대를 올리는 방식을 정할 때 이 빈도도 함께 본다. (#903 리뷰)
- **로컬에서 프론트엔드 연결**: 개발 서버는 같은 도메인에서 `/api/`만 백엔드로 넘겨(#10) 쿠키가 그대로 동작한다. 로컬은 프론트엔드(3000)와 백엔드(8080)의 포트가 달라, Next.js가 `/api/` 요청을 백엔드로 넘기는 설정(rewrites)이 필요하다. 프론트엔드 구조를 정할 때 함께 정한다. CORS는 열지 않았다.
- **가입 직후 로그인**: 지금은 가입한 뒤 로그인을 따로 부른다. 가입 응답에서 바로 쿠키를 내릴지는 가입 화면을 붙일 때 정한다.
- **소셜 로그인, 비밀번호 변경·찾기, 이메일 인증, 회원 탈퇴, 프로필 수정, 가족 공유 권한, 관리자 계정**: 스프린트 1 이후의 member에서 다룬다.

## 참고

- Spring Security의 리소스 서버는 요청에 토큰이 있으면 공개 경로에서도 먼저 검증하고, 실패하면 401로 끝낸다. 그래서 공개 경로에서는 토큰을 읽지 않게 했다(`CookieBearerTokenResolver`).
- 토큰 검증은 만료 시각에 60초의 허용 오차를 둔다(Spring Security 기본값). 만료된 토큰이 최대 60초 더 통과할 수 있다.
- `ddl-auto: update`로 `member` 테이블을 처음 만들 때 `constraint "uk_member_email" … does not exist, skipping` 경고가 한 번 남는다. 오류가 아니다. 테이블이 이미 있으면 남지 않는다.
- `SERVER_FORWARD_HEADERS_STRATEGY=native`는 Tomcat이 내부망 주소(Docker 네트워크 포함)에서 온 `X-Forwarded-Proto`만 믿게 한다. 이 설정을 켜고 `X-Forwarded-Proto: https`로 요청했을 때 쿠키에 `Secure`가 붙는 것을 확인했다.
