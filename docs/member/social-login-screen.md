# 소셜 로그인 화면 (카카오·구글)

관련 이슈: [#339](https://github.com/likelion-backendschool-9th/pawmento/issues/339) · 백엔드: [소셜 로그인](social-login.md) (#40)

## 한눈에
- 끝나면: 로그인 화면의 카카오·구글 버튼이 데모 계정 대신 실제 제공자 동의 화면으로 가고, 돌아온 콜백 화면(`/auth/callback/{provider}`)이 이 탭에서 시작한 요청인지 확인한 뒤에만 인가 코드를 `POST /api/v1/auth/oauth/{provider}`로 보내 로그인한다.
- 결정 필요: 없음
- 규모: 4단계

## 1. 인가 요청 시작 (#339-R1)
버튼을 누르면 화면이 state를 만들어 이 탭에 저장하고, 제공자 인가 주소로 이동한다.

#339-S1 카카오 [테스트]
- Given 빌드 인자 `NEXT_PUBLIC_KAKAO_CLIENT_ID`가 있다
- When  `/sign-in?returnTo=/pets`에서 카카오로 계속하기를 누른다
- Then  `https://kauth.kakao.com/oauth/authorize`로 이동하고, `response_type=code`, `client_id`, `redirect_uri=<현재 origin>/auth/callback/kakao`, `state`가 실린다
- Then  `sessionStorage`에 `{provider: "kakao", state, returnTo: "/pets"}`가 저장된다

#339-S4 구글 [테스트]
- Given 빌드 인자 `NEXT_PUBLIC_GOOGLE_CLIENT_ID`가 있다
- When  구글로 계속하기를 누른다
- Then  `https://accounts.google.com/o/oauth2/v2/auth`로 이동하고, S1의 값에 더해 `scope=openid email profile`이 실린다

## 2. 콜백에서 로그인 (#339-R2)
콜백 화면은 저장한 state와 돌아온 state가 같을 때만 code를 서버에 보낸다.

#339-S2 정상 [테스트]
- Given S1·S4로 시작해 제공자 동의를 마쳤다
- When  `/auth/callback/{provider}?code=…&state=…`로 돌아온다
- Then  `POST /api/v1/auth/oauth/{provider}`에 `{code, state, redirectUri}`를 보낸다. `redirectUri`는 S1과 같은 값이다
- Then  로그인되고 세션 출처는 `http`다. 처음이면 가입과 함께 로그인된다(#40-S1)
- 실제 제공자 로그인은 PR 본문에 직접 확인 결과를 적는다

#339-S3 이동 [직접]
- Given S2로 로그인했다
- Then  저장한 `returnTo`(없으면 `/home`)로 `router.replace` 이동한다
- When  뒤로 가기를 누른다
- Then  콜백 화면으로 돌아오지 않는다(제공자 동의 화면이 나오는 것은 다른 사이트의 기록이라 그대로 둔다)

#339-S5 state 확인 [테스트]
- Given 저장한 state가 있거나 없다
- When  콜백이 같은 state로 오면 returnTo를 돌려주고, state가 없거나 다르거나, 제공자가 다르거나, 이 탭에서 시작하지 않았으면 막는다
- Then  막은 경우 서버를 부르지 않고 "로그인 요청을 확인하지 못했어요. 다시 로그인해 주세요."를 보여 준다
- Then  맞든 틀리든 저장한 값은 지워서, 같은 state로 다시 로그인할 수 없다

## 3. 실패와 취소 (#339-R3)

#339-S6 다른 방법으로 가입된 이메일 [테스트]
- Given 같은 이메일로 이메일 가입한 회원이 있다
- When  S2를 한다
- Then  서버의 409 문구를 그대로 보여 주고 로그인 상태가 되지 않는다. "로그인 화면으로 돌아가기"로 돌아갈 수 있다

#339-S7 동의 취소 [직접]
- When  제공자 동의 화면에서 취소한다
- Then  콜백에 `error`만 오고, 저장한 state를 지운 뒤 `/sign-in`으로 돌아간다

## 4. 데모 유지 (#339-R4)

#339-S8 체험·키 없음 [직접]
- Given 화면 체험(`?preview=1`)이거나 그 제공자의 Client ID 빌드 인자가 비어 있다
- When  그 버튼을 누른다
- Then  지금처럼 탭 안의 데모 계정으로 들어가고, "소셜 로그인은 현재 데모로 동작해요."가 보인다

## 범위 밖
- 네이버 로그인: #40-S12와 함께 후속으로 다룬다
- 소셜 계정 연결·해제: [소셜 계정 연결·해제](social-account-link.md)(#109)에서 서버가 state를 발급하는 방식으로 다룬다
- iOS 홈 화면 PWA에서 리다이렉트 동작 확인
- 이미 로그인한 뒤 뒤로 가기로 제공자 화면에서 다시 진행한 경우: state를 이미 써서 S5 문구가 나온다. 로그인 상태는 그대로라 따로 처리하지 않는다

## 작업 순서
1. 인가 주소 만들기와 state 저장·확인 — S1, S4, S5
   - 파일: `frontend/features/member/oauth.ts`, `frontend/tests/social-login.test.ts`
2. 인가 코드로 로그인하는 API와 세션 — S2, S6
   - 파일: `features/member/api/memberApi.ts`, `features/member/session.ts`
3. 콜백 화면 — S2, S3, S5~S7
   - 파일: `app/(auth)/auth/callback/[provider]/page.tsx`, `features/member/components/SocialCallbackScreen.tsx`
4. 버튼 연결과 빌드 설정 — S1, S4, S8
   - 파일: `features/member/components/AuthScreen.tsx`, `frontend/Dockerfile`, `compose.yaml`, `compose.override.yaml`, `.github/workflows/ci.yml`, `docs/deploy.md`
   - 확인: `cd frontend && npx tsc --noEmit && npm test && npm run lint`, `docker compose up -d --build` 후 S2·S3·S7·S8 직접 확인

## 정한 것
- state는 화면이 만든다. 백엔드는 세션 없이 쿠키만 써서 시작 요청과 콜백을 이어 줄 곳이 없다. `crypto.randomUUID()`로 만들고 `sessionStorage`에 둔다. 같은 탭이면 제공자에 다녀와도 남고, 다른 사람이 보낸 링크로 열린 탭에는 없다(로그인 CSRF 방어).
- 저장한 값은 비교하기 전에 지운다. 맞든 틀리든 한 번만 쓴다.
- 토큰 교환의 `redirectUri`는 인가 요청과 같은 함수(`callbackUri`)로 만든다. 다르면 제공자가 code를 거절한다.
- `returnTo`는 로그인 화면이 이미 검사한 값(`/`로 시작하고 `//`·`\`가 없음)만 저장한다.
- Client ID는 인가 주소에 실려 브라우저에 공개되는 값이라 `NEXT_PUBLIC_` 빌드 인자로 받는다. Secret은 백엔드 `.env`에만 둔다. 저장소 Variables와 서버 `.env`에 같은 값을 넣는다(`docs/deploy.md`).
- 콜백 화면은 개발 모드에서 effect가 두 번 돌아도 한 번만 실행한다(`useRef`). 두 번째 실행은 이미 지운 state로 실패를 띄우고, code를 두 번 보내게 된다.

## 가정
- 카카오·구글 콘솔에 Redirect URI(`<origin>/auth/callback/kakao`, `/google`)를 로컬(3000·8000)과 개발 서버 주소로 등록한다. 글자 하나까지 같아야 한다.
- `crypto.randomUUID()`는 보안 컨텍스트(HTTPS·localhost)에서만 있다. 휴대폰에서 `http://192.168.x.x`로 접속해 확인하는 경우는 지원하지 않는다.
