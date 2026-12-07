# 관리자 회원 기본 조회 API와 화면 연결

[이슈 #665](https://github.com/likelion-backendschool-9th/pawmento/issues/665) · [회원 조회 데모 #794](members.md) · [상위 회원 조회 기준 #645-R2](README.md#645-r2-회원-조회) · [질문 관리 화면 연동 #750](question-screen.md)

## 한눈에

- 끝나면: 관리자가 `/admin/members`에서 회원 ID 또는 `닉네임#태그`로 실제 회원을 찾아 회원 ID·닉네임·태그·가입 시각·계정 상태를 본다.
- 결정 필요: member 담당 확인 3건(조회 포트의 모양과 위치, 탈퇴 회원 노출, 가입 시각 기준). 아래 [질문](#질문)
- 규모: 3단계(백엔드 PR 1, 프론트 PR 1). member 포트는 member 담당이 먼저 제공한다.

## 질문

member 담당 확인이 필요하다. 답에 따라 #665-S1·S2의 기대값이 달라진다.

- Q1: 조회 포트를 아래 [member 조회 포트](#member-조회-포트)의 모양으로 member에 둘까요? #751 가입 집계(#815)처럼 member 쪽(유스케이스·서비스·영속 조회)은 member 담당이 구현하고, 관리자 쪽(컨트롤러·어댑터·화면)은 #665에서 구현한다.
- Q2: 탈퇴 처리 중(`WITHDRAWN`, 하드 삭제 전)인 회원도 조회 결과로 보여 줄까요? 기본안은 보여 주고 상태를 `WITHDRAWN`으로 표시하는 것이다. 문의·신고 확인 중에 탈퇴한 회원을 "없음"과 구분하기 위해서다. 보여 주지 않기로 하면 404로 응답한다.
- Q3: 가입 시각은 회원 행 생성 시각(`createdAt`)으로 할까요? #751 가입 집계는 가입 완료 시각(`signupCompletedAt`)을 쓰지만, 동의를 마치지 않은 회원은 이 값이 비어 있다. 회원 조회는 계정이 언제 생겼는지 확인하는 용도라 `createdAt`을 기본안으로 둔다.

## 요구사항

### #665-R1 회원 기본 조회 API

- `GET /api/v1/admin/members`는 `memberId` 하나, 또는 `nickname`과 `tag`를 함께 받는다. 정확히 한 가지 방식만 받는다. 닉네임은 앞뒤 공백을 빼고 대소문자를 포함해 정확히 일치해야 하며, 태그는 숫자 4자리다.
- 찾으면 200으로 `memberId`, `nickname`, `tag`, `joinedAt`(ISO-8601 UTC), `status`(`ACTIVE`·`WITHDRAWN`)를 반환한다. 이메일·역할·인증·동의 정보와 반려동물·신고 정보는 응답에 넣지 않는다.
- 조회 방식이 둘 다 오거나 둘 다 없거나, `memberId`가 양의 정수가 아니거나, `nickname`만·`tag`만 오거나, 앞뒤 공백을 뺀 닉네임이 비었거나, 태그가 숫자 4자리가 아니면 400 `VALIDATION`이다. 형식은 맞지만 일치하는 회원이 없으면 404 `NOT_FOUND`다.
- 요청마다 현재 DB 역할로 관리자인지 확인한다. 비로그인은 401, 일반 회원과 역할이 회수된 기존 관리자 세션은 403이다. [공통 권한 기준](dashboard.md#645-r5-관리자-권한과-응답)

### #665-R2 실제 회원 조회 화면

- HTTP 세션의 관리자가 `/admin/members`를 열면 #794 데모와 같은 검색 화면을 쓰고, 검색은 R1 API로 보낸다. 실제 모드 메뉴에 회원 조회를 더한다.
- 입력은 요청 전에 확인한다. 앞뒤 공백을 뺀 값이 숫자만이면 `memberId`로 보낸다. `#`가 있으면 마지막 `#`를 기준으로 앞을 `nickname`, 뒤를 `tag`로 보낸다. 태그가 숫자 4자리가 아니거나 닉네임이 비었으면 요청하지 않고 입력 오류를 표시한다. 서버의 400도 같은 입력 오류로 안내한다. 데모의 `예시-101` 표기는 데모 출처에서만 받는다.
- 404는 ‘일치하는 회원을 찾을 수 없어요’, 그 밖의 실패와 응답 모양이 맞지 않는 경우는 일시 오류로 안내한다. 다시 시도하면 마지막으로 제출한 조건으로 다시 조회한다. 새 검색을 제출한 뒤 이전 요청의 응답이 늦게 오면 버린다.
- 결과에는 회원 ID, 닉네임#태그, 한국 시간 가입 시각, 계정 상태(`ACTIVE` 정상·`WITHDRAWN` 탈퇴 처리 중)를 표시한다. 소유 반려동물 수와 관련 신고·조치 이력은 [#748](https://github.com/likelion-backendschool-9th/pawmento/issues/748) API가 연결될 때까지 실제 화면에 두지 않는다.
- 401은 로그인 안내, 403은 권한 안내로 바꾸고 결과를 비운다. 로그아웃·계정 전환 뒤 이전 세션의 결과나 늦은 응답을 표시하지 않는다.

## 화면과 데이터 흐름

| 위치 | 하는 일 |
| --- | --- |
| member 입력 포트 | 회원 ID 또는 닉네임·태그로 회원 한 명의 기본 정보를 돌려준다. member 담당 구현 |
| admin 백엔드 | `AdminMemberController`(`/api/v1/admin/members`)와 입력 검증, `LookupMemberUseCase`·서비스, 현재 관리자 확인(기존 `CheckAdminAccessPort`), member 입력 포트를 부르는 `adapter/out/member/` 어댑터 |
| admin 프론트 `api` | `adminMemberApi.ts`의 `createAdminMemberApi(http)`가 응답 필드와 `status` 값을 확인한다. `adminMemberSource.ts`가 데모 출처와 HTTP 출처를 같은 모양으로 만든다 |
| admin 프론트 `utils` | `memberLookupState.ts`가 입력 해석, 늦은 응답 버리기, 오류 구분을 맡는다. 단위 테스트는 여기를 본다 |
| 회원 조회 화면 | `AdminMemberPreview`의 검색·결과 부분을 출처를 받는 화면으로 나눈다. 데모는 지금처럼 소유 수와 이력을 덧붙인다 |
| 실제 진입 | `AdminMemberScreen`이 HTTP 출처를 넘긴다. `AdminWorkspace`의 실제 경로와 메뉴에 `/admin/members`를 더한다 |

- 관리자 회원 API는 공용 구성(`app/composition.ts`)에 `adminMembers: createAdminMemberApi(http)` 한 줄로 연결한다. 공용 파일이므로 구현 PR에 변경 줄을 따로 적는다.
- 데모 세션으로 `/admin/members`를 열면 기존 브라우저 데모(`AdminScreen`)를 그대로 쓴다.

### member 조회 포트

member가 입력 포트를 제공하고 admin이 out 포트 어댑터로 부른다. #815와 같은 방식이다. 이름과 패키지는 member 담당이 정한다.

```java
// member/application/port/in
public interface FindMemberForAdminUseCase {
  Optional<AdminMemberResult> find(FindMemberForAdminQuery query);
}
// memberId 또는 (nickname, tag) 중 하나. 입력 형식 검증은 admin 컨트롤러가 먼저 한다
public record FindMemberForAdminQuery(Long memberId, String nickname, String tag) {}
public record AdminMemberResult(Long memberId, String nickname, String tag, Instant joinedAt, String status) {}
```

- 기존 포트는 쓰지 않는다. `GetMemberUseCase`의 `MemberResult`는 이메일·역할을 담고 가입 시각과 상태가 없다. `GetMemberProfileUseCase`는 탈퇴 회원을 404로 숨기고 가입 시각과 상태가 없다.
- 영속 조회는 기존 `LoadMemberPort`의 ID 조회와 `loadByNicknameAndTag`를 쓸 수 있다. 하드 삭제된 회원은 결과가 없다.

## 시나리오

### #665-S1 ID와 닉네임·태그로 같은 회원 조회 [테스트]

- Given 관리자 세션이 있고, 닉네임이 `콩이아빠`로 같고 태그가 `0101`·`0202`인 회원 A·B가 있다. A의 ID는 101이다.
- When `?memberId=101`과 `?nickname=콩이아빠&tag=0101`로 각각 조회한다.
- Then 둘 다 200과 A의 `memberId`·`nickname`·`tag`·`joinedAt`·`status: ACTIVE`를 받는다. 응답에 `email`·`role` 필드가 없다.
- When `?nickname=콩이아빠&tag=0303`과 `?memberId=999999`로 조회한다.
- Then 404 `NOT_FOUND`다.

### #665-S2 입력 오류와 탈퇴 회원 [테스트]

- Given 관리자 세션이 있다.
- When `?nickname=콩이아빠`, `?tag=0101`, `?memberId=101&nickname=콩이아빠&tag=0101`, `?memberId=abc`, `?memberId=0`, `?nickname=%20&tag=0101`, `?nickname=콩이아빠&tag=12a4`, 조건 없음으로 조회한다.
- Then 모두 400 `VALIDATION`이다.
- Given 회원 C가 탈퇴 처리 중(하드 삭제 전)이다.
- When C의 ID와 C의 닉네임·태그로 각각 조회한다.
- Then 둘 다 200과 `status: WITHDRAWN`이다. (Q2 답에 따라 404로 바뀜)

### #665-S3 관리자 권한 [테스트]

- Given 비로그인, 일반 회원, 관리자 세션이 있다.
- When 각각 `?memberId=101`로 조회하고, 현재 DB 역할에서 ADMIN을 회수한 뒤 기존 관리자 세션으로 다시 조회한다.
- Then 401, 403, 200, 403이다.

### #665-S4 실제 화면 검색과 입력 확인 (R2) [테스트·직접]

- Given 관리자가 실제 `/admin/members`를 열었다.
- When `101`, ` 콩이아빠#0101 `, `콩#이#0101`, `콩이아빠`, `콩이아빠#12a4`, `#0101`, `예시-101`을 차례로 검색한다.
- Then 앞의 셋은 각각 `memberId=101`, `nickname=콩이아빠&tag=0101`, `nickname=콩#이&tag=0101` 요청을 보낸다. 찾은 회원은 기본 정보와 한국 시간 가입 시각으로 보여 준다. 뒤의 넷은 요청 없이 입력 오류다. 소유 수와 신고 이력 영역은 없다.
- When 서버가 404를 반환한다.
- Then ‘일치하는 회원을 찾을 수 없어요’를 표시한다.

### #665-S5 오류 재시도·권한·세션 (R2) [테스트·직접]

- Given A를 검색한 요청이 일시 오류(500)로 실패했다.
- When 검색어를 다시 입력하지 않고 ‘다시 시도’를 누른다.
- Then 같은 `memberId=101` 요청을 다시 보내 A를 표시한다.
- Given A를 검색한 뒤 응답 전에 B를 검색했고, A의 응답이 B보다 늦게 온다.
- Then B의 결과만 보인다.
- Given 요청이 401·403을 반환하거나, 응답 전에 로그아웃·계정 전환이 일어난다.
- Then 401은 로그인 안내, 403은 권한 안내이고 이전 결과가 비워진다. 이전 세션의 늦은 응답은 표시되지 않는다.
- 데모 `/admin-preview?view=members`의 #794-S1~S3 동작은 그대로다.

## 범위 밖

- 소유 반려동물 수와 관련 신고·조치 이력 API 및 화면 연결은 [#748](https://github.com/likelion-backendschool-9th/pawmento/issues/748)에서 한다. 실제 화면은 그때 해당 영역을 연다.
- 닉네임 일부 검색, 목록·페이지 조회, 계정 상태 변경과 권한 부여는 하지 않는다. 이메일·인증 정보는 조회하지 않는다.
- 검색어를 주소에 남기지 않는다. 회원 식별 정보가 브라우저 기록과 접속 로그에 남지 않게 하기 위해서다.
- 기존 `/admin/notices`와 데모 세션의 `AdminScreen`은 바꾸지 않는다.

## 작업 순서

1. member 담당이 조회 포트를 제공한다. 관리자 쪽에서 컨트롤러·입력 검증·권한 확인·어댑터를 연결한다 — S1, S2, S3
   - 파일: `admin/adapter/in/web/AdminMemberController.java`, `admin/application/port/in·out`, `admin/application/service/LookupMemberService.java`, `admin/adapter/out/member/`
   - 확인: `./gradlew test --tests '*AdminMemberController*' --tests '*LookupMember*'`
2. 프론트에 관리자 회원 API·출처·상태를 더하고 공용 구성에 연결한다. 회원 조회 화면을 출처를 받게 나누고 데모 출처가 기존 동작을 유지하는지 확인한다 — S4, S5, #794-S1~S3
   - 파일: `features/admin/api/adminMemberApi.ts`, `features/admin/api/adminMemberSource.ts`, `features/admin/types/adminMember.ts`, `features/admin/utils/memberLookupState.ts`, `features/admin/components/AdminMemberPreview.tsx`, `app/composition.ts`, `tests/admin-member.test.ts`
   - 확인: `node --experimental-strip-types --test tests/admin-member.test.ts tests/admin-entry.test.ts tests/dependency-boundaries.test.ts`, `npx tsc --noEmit`, `npm run lint`
3. 실제 `/admin/members` 진입과 메뉴를 연결하고, 로컬 서버에서 관리자·일반 회원 세션으로 시나리오를 직접 확인한다 — S4, S5
   - 파일: `features/admin/components/AdminMemberScreen.tsx`, `features/admin/components/AdminWorkspace.tsx`

2·3단계는 프론트 PR 하나로 올린다.

## 정한 것

- #665에서 API와 실제 화면 연결을 함께 한다. #749는 데모(#794) 완료로 닫혔으므로 실제 화면 연결을 이 이슈로 옮긴다.
- member는 입력 포트만 제공하고 관리자 컨트롤러와 화면은 admin 패키지에 둔다. #751 가입 집계(#815)와 같은 나눔이다.
- 데모와 실제 화면은 같은 회원 조회 화면을 쓰고 진입점에서 출처만 넘긴다. [#645-R11](dashboard.md#645-r11-개발용-데모와-실제-검증), #750·#752와 같은 방식이다.
- 실제 화면은 마지막 `#`를 기준으로 닉네임과 태그를 나눈다. `#` 금지 규칙(#450)은 가입과 닉네임 변경 때만 검사해서, 그 전에 저장된 닉네임에는 `#`가 있을 수 있다. 데모 데이터에는 그런 닉네임이 없어 데모의 입력 규칙은 바꾸지 않는다.

## 가정

- 응답의 시각은 다른 API처럼 UTC ISO-8601로 주고 화면에서 한국 시간으로 바꾼다.
- 닉네임 일치는 저장된 값과의 정확한 비교다. 정규화(유니코드·대소문자)는 하지 않는다.
- 동의를 마치지 않은 회원도 행이 있으면 조회되고 `ACTIVE`로 보인다. 동의하지 않아 바로 탈퇴 처리된 회원은 하드 삭제 전까지 `WITHDRAWN`으로 보인다.

## 참고

- `닉네임#태그`는 고유하고(`uk_member_nickname_tag`), 탈퇴해도 하드 삭제 전까지 닉네임과 태그가 남는다. 그래서 탈퇴 처리 중인 회원도 닉네임·태그로 찾을 수 있다.
- 실제 관리자 화면(`AdminWorkspace`)은 계정과 세션 세대를 키로 다시 그려지므로, 계정을 바꾸면 화면 상태가 새로 시작된다. 같은 세션 안의 늦은 응답은 화면이 직접 버린다.
- [회원 닉네임·태그 규칙](../member/account-tag.md) · [가입·첫 기록 집계 #751](activation-metrics.md) · [운영 현황 화면 연동 #752](dashboard-screen.md)
