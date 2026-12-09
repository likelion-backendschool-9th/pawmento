# 관리자 회원 목록, 소유 수와 관련 신고 조회

[이슈 #748](https://github.com/likelion-backendschool-9th/pawmento/issues/748) · [회원 기본 조회 #665](member-lookup.md) · [회원 조회 데모 #794](members.md) · [상위 회원 조회 기준 #645-R2](README.md#645-r2-회원-조회) · [신고 관리 계약 #92](report-management.md)

## 한눈에

- 끝나면: 관리자가 실제 `/admin/members`를 열면 전체 회원 목록을 최근 가입 순으로 보고, 목록에서 고르거나 회원 ID·`닉네임#태그`로 찾은 회원의 직접 소유한 반려동물 수와 그 회원이 신고자이거나 신고 대상 작성자인 신고 목록(관계·상태·접수 시각·처리 시각)을 최근 것부터 본다. 신고 ID를 누르면 신고 상세(#745)가 열린다.
- 정함: 전체 회원 목록을 읽는 member 입력 포트([#748-R4](#748-r4-전체-회원-목록-api))는 member 담당이 [#959](https://github.com/likelion-backendschool-9th/pawmento/issues/959)에서 새로 만든다. 이름·패키지는 member 담당이 정한다. (고침 #748: member 담당 확인)
- 규모: 5단계(member 포트 PR 1, 백엔드 PR 2, 프론트 PR 2)

## 요구사항

### #748-R1 소유 반려동물 수

- `POST /api/v1/admin/members/lookup`(#665-R1)의 200 응답에 `ownedPetCount`(0 이상 JSON 정수)를 더한다. 그 회원이 `owner_member_id`인 반려동물 수이고, 가족으로만 참여한 반려동물은 세지 않는다.
- 요청·권한·404 규칙은 #665-R1 그대로다. 소유 수는 회원을 찾은 뒤에만 센다.

### #748-R2 관련 신고 조회 API

- `POST /api/v1/admin/members/reports`는 JSON 본문으로 `{"memberId": "101", "cursor": "1003", "size": 20}`을 받는다. `cursor`와 `size`는 빠뜨릴 수 있다. 회원 ID를 주소에 두지 않는 이유는 #665와 같다(nginx 오류 로그에 회원 식별자가 남지 않게).
- 그 회원이 신고자(`reporter_id`)이거나 신고 대상 작성자(`target_author_id`)인 신고를 `reportId` 내림차순으로 돌려준다. 상태는 거르지 않고 PENDING·RESOLVED·DISMISSED를 모두 준다.
- 이 API는 회원이 지금 있는지 member에 묻지 않고, 신고 행의 `reporter_id`·`target_author_id`로만 거른다. 그래서 회원 기본 조회(#665)에서 404인 회원(보관 기한이 지난 탈퇴, 동의 거절 탈퇴, 하드 삭제)도 그 ID의 신고 행이 남아 있으면 돌려준다. 신고 행이 없으면 빈 목록이다. 화면은 기본 조회가 성공한 회원만 이력을 읽으므로(R3), 이 경우는 API에서만 보인다. [정한 것](#정한-것) 참고.
- 항목은 `reportId`(십진 문자열), `relation`(`REPORTER`·`TARGET_AUTHOR`), `status`, `reasonType`, `targetType`, `createdAt`, `processedAt`(처리 전이면 null)이다. 사유 상세, 스냅샷 제목·본문, 처리 메모, 처리자 ID, 상대 회원 ID는 넣지 않는다. 이 값들은 신고 상세(#92-R2)에서 본다.
- 페이지는 신고 목록(#92-R1)과 같다. `size` 생략 시 20, 허용 1~50. `cursor`는 마지막으로 받은 `reportId`의 양의 십진 문자열이고 `reportId < cursor`로 다음 페이지를 읽는다. 더 있을 때만 `nextCursor`에 마지막 항목의 ID를 주고, 마지막 페이지와 빈 목록은 `nextCursor: null`이다.
- 다음은 400 `VALIDATION`이다: `memberId`가 #665-R1의 범위 밖이거나 문자열이 아님, `cursor`가 양의 Long 십진 문자열이 아님, `size`가 1~50 정수가 아님, JSON이 깨짐. `Content-Type: application/json`이 아니면 415다.
- 요청마다 현재 DB 역할로 관리자인지 확인한다. 비로그인 401, 일반 회원과 역할이 회수된 관리자 세션 403이다. [공통 권한 기준](dashboard.md#645-r5-관리자-권한과-응답)

### #748-R3 실제 회원 조회 화면

- 실제 `/admin/members`에서 회원을 찾으면(검색, 목록에서 고르기, 신고 상세의 ‘회원 보기’ 모두 같다) 기본 정보 아래에 ‘직접 소유한 반려동물 n마리’와 ‘관련 신고와 조치’ 표를 연다. 표 칸은 신고 ID, 회원 관계(신고자·신고 대상 작성자), 접수 시각, 상태, 처리 시각이고 시각은 한국 시간이다.
- 신고 이력은 회원을 찾은 뒤 R2 API로 첫 페이지를 따로 읽는다. ‘다음’은 받은 `nextCursor`로, ‘이전’은 화면 메모리에 둔 앞 커서로 간다. `nextCursor`가 null이면 ‘다음’을 끈다. 커서는 주소에 두지 않는다(회원을 주소에 두지 않으므로). 다른 회원을 찾으면 첫 페이지부터 다시 읽는다.
- 신고 ID를 누르면 그 신고의 상세 화면(#745)을 연다. 신고 화면은 신고 ID와 상태를 주소에서 읽으므로(#745-R1) 그 신고의 상태 첫 페이지 옆에 상세를 여는 주소(`/admin/reports?status=…&report=…`)로 간다. 회원 ID와 커서는 이 주소에 넣지 않는다. (고침 #748: 신고 화면이 신고 ID를 주소에서만 읽어 상태로 넘길 자리가 없고, 신고 ID는 #745에서 이미 주소에 둔다)
- 이력이 없으면 ‘이 회원과 관련된 신고가 없어요.’를 보여 준다. 이력 조회만 실패하면 기본 정보와 소유 수는 그대로 두고 표 자리에 일시 오류와 ‘다시 시도’를 둔다. 다시 시도는 실패한 커서로 한 번 더 읽는다.
- 401은 로그인 안내, 403은 권한 안내로 바꾸고 결과를 비운다. 이때 이미 불러온 전체 회원 목록(R5)도 함께 내린다. 다른 회원이나 다른 페이지를 고른 뒤 이전 요청의 응답이 늦게 오면 버린다. (고침 #748: 목록이 먼저 열린 뒤 회원 조회·관련 신고가 401·403이면 회원 정보가 목록에 남던 것, PR #1008 리뷰)
- 데모 `/admin-preview?view=members`도 같은 표를 쓴다. 데모의 ‘조치 이력’ 칸(처리 메모)은 ‘처리 시각’으로 바뀌고, 예시 데이터에서 같은 커서 방식으로 이동한다. (고침 #748: 실제 API가 처리 메모를 주지 않으므로 같은 칸을 쓴다)

### #748-R4 전체 회원 목록 API

- `POST /api/v1/admin/members/list`는 JSON 본문으로 `{"cursor": "1003", "size": 20}`을 받는다. 둘 다 빠뜨릴 수 있고, 빈 본문 `{}`은 첫 페이지다. 커서가 회원 ID라서 주소에 두지 않는다. #665와 같은 이유(nginx 오류 로그에 회원 식별자가 남지 않게)다.
- 회원 기본 조회(#665-R1)의 조회 대상과 같은 회원을 `memberId` 내림차순(최근 가입 순)으로 돌려준다. 탈퇴하지 않은 회원과 보관 기한(탈퇴 시각 + 30일) 안의 탈퇴 회원이 들어가고, 보관 기한이 지난 회원·동의 거절 탈퇴 회원·하드 삭제된 회원은 빠진다. 목록에 보이는 회원은 모두 기본 조회에서도 찾을 수 있다.
- 항목은 기본 조회 응답과 같은 `memberId`(십진 문자열), `nickname`, `tag`, `createdAt`(UTC ISO-8601), `status`(`ACTIVE`·`WITHDRAWN`)다. 이메일·역할·인증·동의 정보, 소유 반려동물 수, 신고 정보는 넣지 않는다. 소유 수와 신고 이력은 회원을 고른 뒤 R1·R2로 읽는다.
- 페이지는 R2와 같다. `size` 생략 시 20, 허용 1~50. `cursor`는 마지막으로 받은 `memberId`의 양의 십진 문자열이고 `memberId < cursor`로 다음 페이지를 읽는다. 더 있을 때만 `nextCursor`에 마지막 항목의 ID를 주고, 마지막 페이지와 빈 목록은 `nextCursor: null`이다.
- 다음은 400 `VALIDATION`이다: `cursor`가 양의 Long 십진 문자열이 아님, `size`가 1~50 정수가 아님, JSON이 깨짐. `Content-Type: application/json`이 아니면 415다.
- 요청마다 현재 DB 역할로 관리자인지 확인한다. 비로그인 401, 일반 회원과 역할이 회수된 관리자 세션 403이다.
- 검색어 필터, 상태 필터, 전체 회원 수는 두지 않는다. 특정 회원은 기존 기본 조회로 찾는다.

### #748-R5 실제 회원 조회 화면의 전체 목록

- 실제 `/admin/members`를 열면 검색 아래에 전체 회원 목록 첫 페이지를 R4로 읽어 보여 준다. 표 칸은 회원 ID, 닉네임#태그, 계정 생성 시각(한국 시간), 계정 상태(정상·탈퇴 처리 중)다.
- 목록의 회원을 누르면 그 회원 ID로 기본 조회(#665-R1)를 실행하고 입력칸에도 그 ID를 넣는다. 결과·소유 수·이력은 검색했을 때와 같다(R3). 고른 행은 `aria-current`로 표시한다.
- 찾은 회원의 상세(기본 정보와 그 아래 소유 수·관련 신고·이용 정지)는 검색 아래 따로 패널로 열고, 패널 맨 위에 ‘회원 상세’ 제목과 닫기(×) 버튼을 둔다. 닫으면 상세와 입력칸, 목록의 현재 행 표시를 비우고 초점을 전체 회원 목록 제목으로 옮긴다. 닫기 전에 보낸 조회의 늦은 응답은 상세를 다시 열지 않는다. 목록 페이지는 그대로 둔다. (고침 #1081)
- ‘다음’은 받은 `nextCursor`로, ‘이전’은 화면 메모리에 둔 앞 커서로 간다. `nextCursor`가 null이면 ‘다음’을 끈다. 커서는 주소에 두지 않는다. 회원 결과를 보다가 목록 페이지를 옮겨도 결과는 그대로 둔다.
- 신고 상세의 ‘회원 보기’로 열려도 목록은 첫 페이지를 함께 읽는다. 기본 조회는 #745-R5대로 넘겨받은 ID로 한 번 나간다.
- 목록이 비면 ‘가입한 회원이 없어요.’다. 목록 조회만 실패하면 검색과 회원 결과는 그대로 두고 목록 자리에 일시 오류와 ‘다시 시도’를 둔다. 다시 시도는 실패한 커서로 한 번 더 읽는다.
- 401은 로그인 안내, 403은 권한 안내로 바꾸고 목록과 결과를 비운다. 목록 조회뿐 아니라 회원 기본 조회나 관련 신고(R3)가 401·403을 받아도 같다. 안내 뒤 다시 검색하면 목록을 첫 페이지부터 새로 읽는다. 다른 페이지를 고른 뒤 이전 요청의 응답이 늦게 오면 버린다. (고침 #748: PR #1008 리뷰)
- 데모 `/admin-preview?view=members`도 같은 목록을 예시 회원으로 보여 주고, 업무 API는 부르지 않는다.

## 화면과 데이터 흐름

| 위치 | 하는 일 |
| --- | --- |
| admin 백엔드 | `LookupMemberService`가 회원을 찾은 뒤 `LoadOwnedPetCountPort`로 소유 수를 더한다. `adapter/out/pet/`의 어댑터가 pet의 `ListPetsUseCase`를 부른다 |
| report 백엔드 | `ListMemberReportsUseCase`·서비스, `FindMemberReportPagePort`와 `ReportPersistenceAdapter`의 조회, 관리자 확인(기존 `CheckReportAdminAccessPort`), `AdminMemberReportController`(`POST /api/v1/admin/members/reports`) |
| admin 프론트 `api` | `adminMemberApi.ts`에 `ownedPetCount` 확인과 `listReports(query)`를 더한다. `adminMemberSource.ts`가 데모와 HTTP 출처를 같은 모양으로 만든다 |
| admin 프론트 `utils` | `memberReportHistoryState.ts`가 커서 기록, 늦은 응답 버리기, 오류 구분을 맡는다 |
| 회원 조회 화면 | `AdminMemberLookup`의 `children` 자리에 소유 수와 이력 표를 실제·데모 공통으로 둔다. 데모 전용 `PreviewMemberExtras`는 이 공통 화면으로 바꾼다 |
| member 입력 포트 | 조회 대상(#665-R1) 회원을 `memberId` 내림차순으로 커서 페이지만큼 돌려준다(R4). member 담당 구현. #665의 `FindMemberForAdminUseCase`와 같은 보관 기한 기준을 쓴다 |
| admin 백엔드(목록) | `AdminMemberController`에 `POST /api/v1/admin/members/list`, `ListMembersUseCase`·서비스, 관리자 확인(기존 `CheckAdminAccessPort`), member 입력 포트를 부르는 `adapter/out/member/` 어댑터 |
| 회원 목록 화면 | 새 `AdminMemberList`가 목록·커서·오류를 맡고, 행을 누르면 `AdminMemberLookup`이 그 회원 ID로 조회한다. 실제·데모 공통이다 |

- 관리자 API는 [관리 대상 도메인이 컨트롤러를 둔다](README.md#담당과-경계). 신고 이력은 report 데이터라 report 패키지에 두고, 경로만 회원 조회와 같은 `/admin/members` 아래에 둔다. 회원 목록은 #665 기본 조회와 같이 admin 컨트롤러가 member 입력 포트를 부른다.

```json
{
  "items": [
    { "reportId": "1004", "relation": "REPORTER", "status": "RESOLVED", "reasonType": "SPAM",
      "targetType": "POST", "createdAt": "2026-12-05T05:00:00Z", "processedAt": "2026-12-06T01:00:00Z" },
    { "reportId": "1003", "relation": "TARGET_AUTHOR", "status": "PENDING", "reasonType": "ABUSE",
      "targetType": "POST", "createdAt": "2026-12-04T05:00:00Z", "processedAt": null }
  ],
  "nextCursor": "1003"
}
```

## 시나리오

### #748-S1 직접 소유한 반려동물만 센다 [테스트]

- Given 관리자 세션이 있다. 회원 A(ID 101)는 반려동물 2마리를 소유하고, 회원 B의 반려동물 1마리에 가족으로 참여한다. B는 소유 1마리다. 회원 C는 가족으로만 참여한다.
- When `{"memberId": "101"}`, B, C를 조회한다.
- Then A는 `ownedPetCount: 2`, B는 1, C는 0이다. 나머지 필드는 #665-S1과 같다.

### #748-S2 관련 신고 목록과 커서 [테스트]

- Given A가 신고자인 신고 1004, A의 글을 다른 회원이 신고한 1003·1001, A와 관계없는 1002가 있다. 1004는 RESOLVED, 1003·1001은 PENDING이다.
- When `{"memberId": "101", "size": 2}`로 읽고, 받은 `nextCursor`로 다음을 읽는다.
- Then 첫 페이지는 1004(`REPORTER`)·1003(`TARGET_AUTHOR`)과 `nextCursor: "1003"`, 둘째 페이지는 1001(`TARGET_AUTHOR`)과 `nextCursor: null`이다. 1002는 없다.
- Then 항목에 `reasonDetail`, `snapshot`, `resolutionNote`, `processedBy`, `reporterId`, `authorId` 필드가 없다. `reportId`와 `nextCursor`는 문자열이다.
- When 관련 신고가 없는 회원 C나 신고 행이 없는 회원 ID `999999`로 읽는다.
- Then 200과 `{"items": [], "nextCursor": null}`이다.
- Given 회원 D(ID 202)가 신고 1005를 하고 글이 신고된 1006의 작성자다. 그 뒤 D가 탈퇴해 하드 삭제됐고, 두 신고 행은 남아 있다(#511 Q6·Q7).
- When `{"memberId": "202"}`로 회원 기본 조회와 관련 신고를 각각 읽는다.
- Then 기본 조회는 404 `NOT_FOUND`이고, 관련 신고는 200과 1006(`TARGET_AUTHOR`)·1005(`REPORTER`)다.

### #748-S3 입력 오류 [테스트]

- Given 관리자 세션이 있다.
- When `{}`, `{"memberId": 101}`, `{"memberId": "0101"}`, `{"memberId": "9223372036854775808"}`, `{"memberId": "101", "cursor": "0"}`, `{"memberId": "101", "cursor": 5}`, `{"memberId": "101", "size": 0}`, `{"memberId": "101", "size": 51}`, `{"memberId": "101", "size": "20"}`, 깨진 JSON으로 읽는다.
- Then 모두 400 `VALIDATION`이다. `Content-Type: text/plain`은 415다.

### #748-S4 관리자 권한 [테스트]

- Given 비로그인, 일반 회원, 관리자 세션이 있다.
- When 각각 `{"memberId": "101"}`로 관련 신고를 읽고, DB 역할에서 ADMIN을 회수한 뒤 기존 관리자 세션으로 다시 읽는다.
- Then 401, 403, 200, 403이다.

### #748-S5 처리된 신고의 처리 시각 [테스트]

- Given 신고 1004를 관리자가 2026-12-06T01:00:00Z에 처리했다(#92 처리·기각 API).
- When A의 관련 신고를 읽는다.
- Then 1004는 `processedAt: "2026-12-06T01:00:00Z"`, PENDING인 1003은 `processedAt: null`이다.
- 처리 시각 컬럼은 #92 처리·기각 PR이 더한다. 이 시나리오는 #748 백엔드 PR과 #92 처리·기각 PR 중 나중에 머지되는 PR이 확인한다. 자세한 나눔은 [작업 순서](#작업-순서)에 둔다. (고침 #748: PR #948 리뷰, 컬럼만 더해서는 조회 매핑이 바뀌지 않으므로 맡을 PR을 정함)

### #748-S6 실제 화면에서 소유 수와 이력 이동 (R3) [테스트·직접]

- Given 관리자가 실제 `/admin/members`를 열었다. A는 관련 신고가 25건, C는 0건이다.
- When A를 찾는다.
- Then ‘직접 소유한 반려동물 2마리’와 신고 20건이 보이고, 요청 본문은 `{"memberId": "101"}`이다. 요청 주소와 화면 주소에 회원 ID와 커서가 없다.
- When ‘다음’을 누른 뒤 ‘이전’을 누른다.
- Then 둘째 페이지는 받은 `nextCursor`로 읽은 5건이고 ‘다음’이 꺼진다. ‘이전’은 첫 페이지 20건을 다시 보여 준다.
- When 둘째 페이지에서 C를 찾는다.
- Then ‘이 회원과 관련된 신고가 없어요.’다. 다시 A를 찾으면 첫 페이지부터 보인다.
- When A의 신고 1004를 누른다.
- Then 신고 1004의 상세 화면이 열린다.

### #748-S7 이력 오류와 늦은 응답 (R3) [테스트·직접]

- Given A의 기본 조회는 성공했고 관련 신고 조회가 500으로 실패했다.
- Then 기본 정보와 소유 수는 남고, 표 자리에 일시 오류와 ‘다시 시도’가 보인다.
- When ‘다시 시도’를 누른다.
- Then 같은 본문으로 한 번 더 읽어 표를 보여 준다.
- Given A의 둘째 페이지 응답이 오기 전에 B를 찾았고, A의 응답이 늦게 온다.
- Then B의 이력만 보인다.
- Given 관련 신고 조회가 401·403을 반환한다.
- Then 401은 로그인 안내, 403은 권한 안내이고 회원 결과와 이력이 비워진다. 실제 화면에서는 전체 회원 목록도 함께 내려간다(S9).
- 데모 `/admin-preview?view=members`의 #794-S1~S3은 그대로 통과한다. 표의 마지막 칸만 ‘처리 시각’이다.

### #748-S8 전체 회원 목록과 커서 [테스트]

- Given 관리자 세션이 있다. 회원 101·102·103이 있고, 104는 탈퇴 10일째, 105는 탈퇴 31일째(하드 삭제 작업 전), 106은 하드 삭제됐다.
- When `{"size": 2}`로 읽고, 받은 `nextCursor`로 다음을 읽는다.
- Then 첫 페이지는 104(`WITHDRAWN`)·103과 `nextCursor: "103"`, 둘째 페이지는 102·101과 `nextCursor: null`이다. 105·106은 없다.
- Then 항목은 `memberId`·`nickname`·`tag`·`createdAt`·`status`만 있고 `email`·`role` 필드가 없다. `memberId`와 `nextCursor`는 문자열이다.
- When `{}`로 읽는다.
- Then 첫 페이지 20건 기준으로 104·103·102·101과 `nextCursor: null`이다.
- When `{"cursor": "0"}`, `{"cursor": 5}`, `{"size": 0}`, `{"size": 51}`, `{"size": "20"}`, 깨진 JSON으로 읽는다.
- Then 모두 400 `VALIDATION`이다. `Content-Type: text/plain`은 415다.
- When 비로그인, 일반 회원, 관리자, ADMIN을 회수한 기존 관리자 세션으로 읽는다.
- Then 401, 403, 200, 403이다.

### #748-S9 실제 화면의 전체 목록 (R5) [테스트·직접]

- Given 관리자가 실제 `/admin/members`를 열었다. 회원이 25명이다.
- Then 최근 가입 순 20명이 보이고, 요청은 `POST /admin/members/list`에 `{}`다. 화면 주소에 회원 ID와 커서가 없다.
- When ‘다음’을 누른 뒤 ‘이전’을 누른다.
- Then 둘째 페이지는 받은 `nextCursor`로 읽은 5명이고 ‘다음’이 꺼진다. ‘이전’은 첫 페이지를 다시 보여 준다.
- When 목록에서 회원 A(101)를 누른다.
- Then `{"memberId": "101"}`로 기본 조회가 한 번 나가 결과·소유 수·관련 신고가 보이고, 입력칸은 `101`, A의 행이 현재 행이다.
- Given 목록 조회가 500으로 실패했다.
- Then 검색은 그대로 쓸 수 있고, 목록 자리에 일시 오류와 ‘다시 시도’가 보인다. 다시 시도는 같은 본문으로 읽는다.
- Given 목록 조회가 401·403을 반환한다.
- Then 401은 로그인 안내, 403은 권한 안내이고 목록과 결과가 비워진다.
- Given 목록이 열린 뒤 목록에서 고른 회원의 기본 조회나 관련 신고가 401·403을 반환한다.
- Then 같은 안내로 바뀌고, 앞서 불러온 목록의 회원 ID·닉네임#태그·시각·상태도 보이지 않는다. 다시 검색하면 목록을 첫 페이지부터 읽는다. (고침 #748: PR #1008 리뷰)
- When 신고 상세에서 작성자의 ‘회원 보기’로 연다.
- Then 목록 첫 페이지와 그 회원의 결과가 함께 보이고, 기본 조회 요청은 한 건이다.

## 범위 밖

- 관련 신고의 상태 필터, 대상 종류 필터, 전체 건수. 필요하면 후속 이슈로 한다.
- 회원 목록의 검색어·상태 필터, 정렬 바꾸기, 전체 회원 수. 특정 회원은 기본 조회로 찾는다.
- 처리 메모·사유 상세·스냅샷을 회원 화면에 보이는 것. 신고 상세(#745)에서 본다.
- 회원 제재, 계정 상태 변경, 권한 부여. [#645-R2](README.md#645-r2-회원-조회)대로 하지 않는다.
- 가족으로 참여한 반려동물 수와 반려동물 목록. 소유 수만 보인다.
- 댓글 신고(#603)의 관계. 대상이 늘면 `targetType`으로 구분되고, 이 API는 대상 종류와 상관없이 같은 기준으로 읽는다.

## 작업 순서

1. 회원 기본 조회에 소유 수를 더한다 — S1
   - 파일: `admin/application/port/out/LoadOwnedPetCountPort.java`, `admin/adapter/out/pet/OwnedPetCountAdapter.java`, `admin/application/service/LookupMemberService.java`, `admin/application/port/in/MemberLookupResult.java`, `admin/adapter/in/web/MemberLookupResponse.java`
   - 확인: `./gradlew test --tests '*AdminMemberController*' --tests '*LookupMember*'`
2. report에 회원 관련 신고 조회를 더한다 — S2, S3, S4
   - 파일: `report/application/port/in/ListMemberReportsUseCase.java`·`ListMemberReportsQuery.java`·`MemberReportItemResult.java`, `report/application/port/out/FindMemberReportPagePort.java`, `report/application/service/ListMemberReportsService.java`, `ReportPersistenceAdapter.java`·`ReportJpaRepository.java`, `db/report-schema.sql`(인덱스 둘), `report/adapter/in/web/AdminMemberReportController.java`·`ListMemberReportsRequest.java`·`MemberReportListResponse.java`
   - 확인: `./gradlew test --tests 'com.pawmento.report.*'`
3. member가 전체 회원 목록 입력 포트를 제공한다 — S8의 조회 대상
   - 담당: member 담당([#959](https://github.com/likelion-backendschool-9th/pawmento/issues/959)). #665의 `FindMemberForAdminUseCase`처럼 member PR로 먼저 올린다
4. admin에 회원 목록 API를 더한다 — S8
   - 선행: 3
   - 파일: `admin/application/port/in/ListMembersUseCase.java`·`ListMembersQuery.java`·`MemberListResult.java`, `admin/application/port/out/` 목록 포트, `admin/adapter/out/member/` 어댑터, `admin/application/service/ListMembersService.java`, `admin/adapter/in/web/AdminMemberController.java`·`ListMembersRequest.java`·`MemberListResponse.java`
   - 확인: `./gradlew test --tests '*AdminMemberController*' --tests '*ListMembers*'`
5. 프론트에 소유 수·이력 표와 전체 목록을 연결한다. 데모를 같은 화면으로 바꾼다 — S6, S7, S9, #794-S1~S3
   - 선행: #745 상세 화면(신고 ID 링크)
   - 파일: `features/admin/api/adminMemberApi.ts`, `features/admin/api/adminMemberSource.ts`, `features/admin/types/adminMember.ts`, `features/admin/utils/memberReportHistoryState.ts`, `features/admin/utils/memberListState.ts`, `features/admin/utils/adminPreviewData.ts`, `features/admin/components/AdminMemberList.tsx`, `features/admin/components/AdminMemberPreview.tsx`, `features/admin/components/AdminMemberScreen.tsx`, `features/admin/components/AdminWorkspace.tsx`, `tests/admin-member.test.ts`
   - 확인: `node --experimental-strip-types --test tests/admin-member.test.ts tests/admin-entry.test.ts tests/dependency-boundaries.test.ts`, `npx tsc --noEmit`, `npm run lint`
   - 나눔: 소유 수·이력 표(S6, S7, #794)는 목록 API를 기다리지 않고 먼저 올리고, 전체 목록(S9)은 4단계가 머지된 뒤 같은 화면에 더한다. (고침 #748: 3단계 member 포트(#959)를 기다리는 동안 화면을 먼저 연결)

3단계는 member 담당 PR로 올린다. 백엔드는 1·2단계를 먼저 올리고 4단계는 3단계 뒤에 따로 올린다. 프론트는 5단계의 나눔대로 두 번 올린다. (고침 #748: 3단계를 기다리는 동안 먼저 올릴 수 있는 것을 나눔)

`processedAt`을 실제 값으로 읽는 일(S5)은 #92 처리·기각 PR과의 머지 순서로 맡을 PR을 정한다. `processed_at` 컬럼을 더하는 것만으로는 2단계의 조회 매핑이 바뀌지 않기 때문이다.

- #748 백엔드 PR이 먼저 머지되면: 2단계는 `processedAt`을 늘 null로 매핑한다. #92 처리·기각 PR이 `processed_at`을 더하면서 `FindMemberReportPagePort`의 조회와 `ReportPersistenceAdapter` 매핑을 그 컬럼에 잇고, S5 테스트를 더한다. [#92 작업 순서](report-management.md#작업-순서) 2단계에도 적어 둔다.
- #92 처리·기각 PR이 먼저 머지되면: 2단계가 처음부터 `processed_at`을 읽고 S5를 같은 PR에서 확인한다.

## 정한 것

- 소유 수는 pet의 기존 `ListPetsUseCase.list(new ListPetsQuery(memberId))` 결과 개수로 센다. 이 포트는 `owner_member_id`가 그 회원인 반려동물만 돌려주어 가족 참여가 빠지고, 회원 한 명의 반려동물 수는 적어 목록을 읽어 세도 된다. pet 파일을 고치지 않는다. 이 포트가 가족 반려동물까지 돌려주게 바뀌면 그때 수만 돌려주는 pet 포트로 바꾼다. (pet 담당 결정)
- 관련 신고는 회원 기본 조회와 따로 읽는다. 이력은 페이지가 있고, 기본 조회는 #665 계약 그대로 한 번에 끝나야 하기 때문이다. [#645-R2](README.md#645-r2-회원-조회)의 ‘페이지가 필요한 신고 이력은 별도 페이지로 조회한다’를 따른다.
- 관련 신고 조회도 회원 ID를 주소가 아니라 POST JSON 본문으로 받는다. #665에서 정한 이유(nginx 오류 로그)가 같다. README의 `GET /api/v1/admin/members/{memberId}/reports` 안은 이것으로 바꾼다.
- 회원 화면의 ‘조치 이력’은 상태와 처리 시각까지만 보인다. 처리 메모는 신고 상세에서만 반환한다는 #92 Q3·Q5를 지키고, 판단에 필요한 내용은 신고 ID로 상세를 열어 본다. 데모의 메모 칸은 이에 맞춰 바꾼다.
- 관련 신고 API는 결과를 돌려주기 전에 회원이 지금 있는지 member에 묻지 않고, 신고 행의 회원 ID로만 거른다. 화면의 회원 확인은 그 앞의 기본 조회(admin → member)가 이미 하므로, API 안에서 다시 묻는 호출(report → member)은 두지 않는다. 탈퇴 회원의 신고 행과 `reporter_id`·`target_author_id`는 하드 삭제 뒤에도 남기로 했고([회원 탈퇴](../member/withdrawal.md) Q6·Q7, #511), 관리자는 신고 목록과 상세에서 이미 같은 신고와 회원 ID를 본다. 그래서 API가 삭제된 회원의 ID로도 신고를 돌려줘도 새로 드러나는 정보는 없다. (고침 #748: PR #948 리뷰, 가정에서 정한 것으로 옮기고 R2·S2에 명시. 이후 문장을 화면 흐름과 구분해 고침)
- 전체 회원 목록을 둔다. 신고에서 출발하지 않는 운영 문의 확인이나 최근 가입 회원 확인에도 회원 조회를 쓰기로 했기 때문이다. 목록은 기본 조회와 같은 조회 대상과 응답 필드만 쓰고, 소유 수·신고 이력은 고른 회원 한 명에 대해서만 읽는다. 행마다 pet·report를 부르지 않기 위해서다. (고침 #748: 전체 회원 목록을 더하기로 함, [#645-R2](README.md#645-r2-회원-조회))
- 목록도 POST 본문으로 받는다. 커서가 회원 ID라 GET 쿼리에 두면 #665에서 피한 nginx 로그 문제가 다시 생긴다.
- 한 신고에서 같은 회원이 신고자이면서 대상 작성자일 수는 없다. 자기 글 신고는 접수에서 막는다(`OwnTargetReportException`). 그래서 `relation`은 하나다.

## 가정

- 소유 수는 지금 소유자 기준이다. 탈퇴해 소유권이 넘어간 반려동물은 새 소유자에게 센다.
- 처리 시각이 연결되기 전 배포에서는 `processedAt`이 늘 null이다. 화면은 null이면 ‘—’로 보인다.

## 참고

- 조회는 `(reporter_id = ? OR target_author_id = ?) AND id < ? ORDER BY id DESC LIMIT size + 1`이다. 지금 `reports`의 인덱스는 PENDING 고유, `(status, id DESC)`, `(target_type, target_id, reporter_id, id DESC)`뿐이라 회원 기준으로 읽으면 전체를 훑는다. `report-schema.sql`에 `(reporter_id, id DESC)`와 `(target_author_id, id DESC)` 인덱스를 `IF NOT EXISTS`로 더한다. PostgreSQL은 두 인덱스를 BitmapOr로 합쳐 읽는다.
- 신고 접수 담당 파일(`report-schema.sql`)에 인덱스 두 줄을 더하므로 그 PR에서 신고 접수 담당 리뷰를 받는다.
- [회원 기본 조회 계약](member-lookup.md) · [신고 목록 커서](report-management.md#목록에서-채택하는-계약) · [신고 목록 화면의 이전·다음](report-list.md)
