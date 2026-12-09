# 관리자 신고의 같은 글 대기 신고 보기와 묶어서 처리

[이슈 #1088](https://github.com/likelion-backendschool-9th/pawmento/issues/1088) · [처리 API 계약 #92-R3](report-management.md#처리-요청) · [신고 목록 화면 #666](report-list.md) · [신고 상세 화면 #745](report-detail.md) · [신고 처리·기각 화면 #746](report-decide.md)

## 한눈에

- 끝나면: 관리자가 신고 목록에서 같은 글에 대기 신고가 여러 건인 행을 "같은 글 대기 N건"으로 알아보고, 상세에서 같은 글의 다른 대기 신고를 본다. 처리할 때 "같은 글 대기 신고 N건도 같은 결과로 처리"를 켜면 그 신고들이 같은 결과·메모로 한 번에 처리된다. 화면을 연 뒤 새로 들어온 신고는 묶이지 않는다.
- 결정 필요: 없음. report 도메인 안의 변경이고, 글 숨김은 지금처럼 한 번만 부른다.
- 규모: 2단계, PR 2개(백엔드, 프론트).

## 요구사항

### #1088-R1 목록의 같은 글 대기 신고 수

- `GET /api/v1/admin/reports`의 항목에 `targetPendingCount`(정수)를 더한다. 그 신고와 같은 대상(`targetType`·`targetId`)의 지금 `PENDING` 신고 수이고, 그 신고가 대기면 자신을 포함한다. 처리·기각 목록의 항목에도 같은 값이 실린다(아직 남은 대기 신고 수).
- 한 페이지의 대상을 모아 한 번에 센다. 항목마다 따로 세지 않는다.
- 화면은 `targetPendingCount`가 2 이상이면 대상 칸에 "같은 글 대기 N건" 배지를 붙인다. 처리·기각 목록에서는 1 이상이면 "같은 글 대기 N건"이다(그 신고 자신은 대기가 아니므로).

### #1088-R2 상세의 같은 글 다른 대기 신고

- `GET /api/v1/admin/reports/{reportId}`와 처리 응답(`PATCH`)에 `samePending`을 더한다. 같은 대상의 `PENDING` 신고 중 이 신고를 뺀 것이고, 신고 ID 오름차순으로 50건까지다. 항목은 `reportId`, `version`, `reasonType`, `createdAt`, `sameVersion`이다. `samePendingMore`(불리언)는 50건을 넘으면 true다.
- `sameVersion`은 그 신고의 `snapshot_target_version`이 이 신고의 것과 같은지다. 보관본이 만료되어 지워져도 버전은 남으므로 늘 값이 있다.
- 신고자 ID와 사유 상세는 싣지 않는다. 그 신고를 열면 상세에서 본다.
- 화면은 처리 영역 위에 "같은 글의 다른 대기 신고 N건" 표(신고 ID, 사유, 접수 시각(KST))를 둔다. 신고 ID를 누르면 그 신고 상세로 간다. `sameVersion`이 false면 "다른 버전" 배지를 붙인다. `samePendingMore`면 표 아래에 "50건까지 보여요. 나머지는 이 처리 뒤에 다시 열어 처리해 주세요."를 둔다. 0건이면 표를 두지 않는다.

### #1088-R3 묶어서 처리

- `PATCH /api/v1/admin/reports/{reportId}` 본문에 `alsoDecide`를 더한다. `[{ "reportId": 정수, "version": 정수 }]`이고 빠뜨리거나 빈 배열이면 지금처럼 한 건만 처리한다. 상세에서 받은 `samePending`의 ID·버전을 그대로 보낸다.
- 형식 오류는 400 `VALIDATION`이다: 50건 초과, 같은 ID 중복, 이 신고 자신의 ID, 0 이하의 ID, 음수 버전, 정수가 아닌 값.
- 한 트랜잭션에서 지금 순서(권한 → 입력 → 이 신고 → 본인 여부 → 상태·버전 → 숨김 → 조건부 갱신)에 묶은 신고를 더한다. 묶은 신고는 각각 같은 대상인지, `PENDING`이고 버전이 맞는지 본다. 하나라도 없거나 다른 대상이거나 이미 처리됐거나 버전이 다르면 409 `CONFLICT`로 전체를 되돌린다(숨김 포함). 처리자가 묶은 신고 중 하나의 신고자면 403이다(대상 작성자는 같은 글이라 이 신고에서 이미 본다).
- 숨김(RESOLVED)은 한 번만 부른다. 그 뒤 이 신고와 묶은 신고를 신고 ID 오름차순으로 조건부 갱신한다. 처리자·처리 시각·결과·메모는 모두 같다.
- 응답은 지금처럼 이 신고의 처리 뒤 상세이고, 묶어서 처리한 수를 `alsoDecidedCount`로 싣는다(한 건이면 0).
- 화면을 연 뒤 새로 들어온 같은 글 신고는 요청에 없으므로 대기로 남는다. 처리 응답의 `samePending`에 보인다.

### #1088-R4 화면의 묶어 처리

- 처리 영역에 `samePending`이 1건 이상이면 "같은 글 대기 신고 N건도 같은 결과로 처리" 체크박스를 둔다. 기본은 꺼져 있다. 다른 버전 신고가 섞여 있으면 옆에 "(다른 버전 M건 포함)"을 붙인다.
- 켜고 저장하면 지금 보이는 `samePending` 전부를 `alsoDecide`로 보낸다. 성공하면 "신고 {1 + alsoDecidedCount}건을 처리했어요."(기각이면 "기각했어요.")를 보이고 목록을 다시 읽는다. 끄고 저장하면 지금과 같다.
- 409는 지금처럼 입력을 남긴 채 안내하고 ‘최신 불러오기’를 둔다. 최신 상세를 읽으면 체크박스의 건수도 새 `samePending`으로 바뀌고 체크는 꺼진다.
- 데모(`/admin-preview?view=reports`)도 같은 표와 체크박스를 쓴다. 예시 데이터에 같은 글 대기 신고를 둔다. 업무 API는 부르지 않는다.

## 시나리오

### #1088-S1 목록의 같은 글 대기 수 [테스트]

- Given 글 P에 대기 신고 A·B·C, 글 Q에 대기 신고 D, 글 P에 기각된 신고 E가 있다.
- When 관리자가 대기 목록과 기각 목록을 부른다.
- Then 대기 목록의 A·B·C는 `targetPendingCount` 3, D는 1이다. 기각 목록의 E는 3이다. 한 페이지를 읽는 동안 같은 글 수 세기는 한 번이다.
- Then 화면은 A·B·C와 E 행에 "같은 글 대기 3건"을 붙이고 D에는 붙이지 않는다.

### #1088-S2 상세의 다른 대기 신고 [테스트]

- Given S1이고, B는 글 P의 버전 1을, A·C는 버전 2를 신고했다. A의 보관본은 만료되어 지워졌다.
- When 관리자가 C의 상세를 부른다.
- Then `samePending`은 A, B 순서이고 A는 `sameVersion: true`, B는 `false`다. 각 항목에 신고자 ID와 사유 상세가 없다. `samePendingMore`는 false다.
- Then 화면은 "같은 글의 다른 대기 신고 2건" 표를 보이고 B 행에 "다른 버전"을 붙인다. 신고 ID를 누르면 그 신고 상세로 간다.

### #1088-S3 묶어서 처리 [테스트]

- Given S2에서 관리자가 C 상세를 열었다.
- When "게시글 숨김", 메모 "반복 신고 확인", `alsoDecide`에 A·B의 ID·버전을 담아 저장한다.
- Then 글 P는 한 번 숨겨지고 A·B·C는 모두 `RESOLVED`이며 처리자·처리 시각·메모가 같다. 응답의 `alsoDecidedCount`는 2, `samePending`은 빈 배열이다.
- Then 화면은 "신고 3건을 처리했어요."를 보이고 대기 목록에서 A·B·C가 빠진다.

### #1088-S4 묶어서 기각 [테스트]

- Given 글 Q에 대기 신고 D·F가 있다.
- When 관리자가 D를 "기각"으로, `alsoDecide`에 F를 담아 저장한다.
- Then D·F는 `DISMISSED`이고 글 Q는 공개 그대로다.

### #1088-S5 그 사이 바뀐 신고가 있으면 전체를 되돌린다 [테스트]

- Given 관리자 X가 C 상세를 연 뒤, 관리자 Y가 B를 먼저 기각했다.
- When X가 "게시글 숨김"과 `alsoDecide`에 A·B(연 때의 버전)를 담아 저장한다.
- Then 409 `CONFLICT`이고 A·C는 대기, 글 P는 공개 그대로다. B는 Y의 기각 그대로다.
- Then 화면은 입력을 남긴 채 안내하고 ‘최신 불러오기’ 뒤 체크박스가 "같은 글 대기 신고 1건"으로 바뀌고 꺼진다.
- 같은 결과로, `alsoDecide`에 다른 글의 신고나 없는 신고 ID를 넣어도 409이고 아무것도 바뀌지 않는다.

### #1088-S6 화면을 연 뒤 들어온 신고는 묶이지 않는다 [테스트]

- Given X가 C 상세를 연 뒤 회원 G가 글 P를 새로 신고했다(H).
- When X가 A·B를 묶어 "게시글 숨김"으로 저장한다.
- Then A·B·C는 처리되고 H는 대기로 남는다. 응답의 `samePending`에 H가 있다.

### #1088-S7 묶은 신고의 신고자인 관리자 [테스트]

- Given 관리자 X가 글 P를 신고한 B의 신고자다.
- When X가 C를 처리하며 `alsoDecide`에 B를 담는다.
- Then 403이고 아무것도 바뀌지 않는다.

### #1088-S8 묶음 형식 오류 [테스트]

- When `alsoDecide`에 51건, 같은 ID 두 번, C 자신의 ID, 0 이하의 ID, 음수 버전, 문자열 ID를 각각 넣는다.
- Then 모두 400 `VALIDATION`이고 신고와 글은 그대로다. `alsoDecide`가 없거나 빈 배열이면 지금처럼 C 한 건만 처리한다.

### #1088-S9 체크박스 기본값과 요청 [테스트]

- Given C 상세의 `samePending`이 A·B다.
- Then 체크박스는 "같은 글 대기 신고 2건도 같은 결과로 처리 (다른 버전 1건 포함)"이고 꺼져 있다.
- When 끈 채 저장하면 요청에 `alsoDecide`가 없다. 켜고 저장하면 A·B의 ID·버전이 담긴다.
- Then 데모도 같은 표와 체크박스로 묶어 처리하고 업무 API 요청은 0건이다.

### #1088-S10 실제 화면 [직접]

- Given 백엔드와 프론트를 함께 띄우고, 같은 글을 세 회원이 신고했다.
- When 관리자가 목록에서 배지를 보고 한 신고를 열어 체크박스를 켜고 "게시글 숨김"으로 저장한다.
- Then 세 신고가 처리되고 글이 숨겨지며 대기 목록에서 모두 빠진다.

## 범위 밖

- 숨긴 글 다시 공개(숨김 철회)와 처리 되돌리기. community 담당과 따로 계획한다.
- 묶을 신고를 하나씩 골라 빼기. 이번에는 보이는 대기 신고 전부를 묶거나 묶지 않는다.
- 같은 글 신고를 한 행으로 합친 목록. 목록은 지금처럼 신고 한 건이 한 행이다.
- 회원 관련 신고(#748-R2)와 운영 현황 신고 수(#747)는 바꾸지 않는다.

## 작업 순서

1. 백엔드: 목록의 `targetPendingCount`, 상세·처리 응답의 `samePending`·`samePendingMore`, 처리 요청의 `alsoDecide`와 `alsoDecidedCount`(R1~R3) — S1~S8의 서버 쪽
   - 파일: `report/adapter/in/web/`의 `DecideReportRequest`·`ReportListItemResponse`·`ReportDetailResponse`, `report/application/port/in/`의 명령·결과, `DecideReportService`·`ListReportsService`·`GetReportDetailService`, `report/application/port/out/`의 같은 대상 조회 포트, `ReportJpaRepository`·`ReportPersistenceAdapter`
   - 확인: Linux 컨테이너에서 `./gradlew test --tests '*Report*' --tests '*HexagonalArchitectureTest'`
2. 프론트: 목록 배지, 상세의 다른 대기 신고 표, 처리 영역의 체크박스, 데모 예시(R1·R2·R4) — S1~S3·S5·S6·S9의 화면 쪽, S10
   - 파일: `features/admin/api/adminReportApi.ts`, `features/admin/types/`, `AdminReportList.tsx`, `AdminReportDetail.tsx`, `AdminReportDecideForm.tsx`, 데모 예시, `tests/`의 관리자 신고 테스트
   - 확인: 프론트 `npm run lint`, `npx tsc --noEmit`, 관련 node:test. S10은 백엔드와 함께 띄워 확인한다.
   - 1이 머지된 뒤 올린다. 새 필드가 없는 응답이면 화면은 배지·표·체크박스를 두지 않는다.

## 정한 것

- 체크박스는 기본으로 꺼 둔다. 같은 글이라도 신고마다 사유가 다를 수 있어 관리자가 표를 본 뒤 켜게 한다.
- 다른 버전을 신고한 대기 신고도 묶는다. 처리는 글에 대한 판단이고 숨김은 지금 글에 걸린다. 대신 표와 체크박스에 "다른 버전"을 보인다.
- 묶은 신고 중 하나라도 맞지 않으면 전체를 되돌린다. 일부만 처리하면 관리자가 어느 것이 남았는지 다시 확인해야 하기 때문이다.
- 묶는 대상은 요청에 담긴 ID·버전으로 정한다. 서버가 저장할 때 같은 글 대기 신고를 다시 모아 처리하면, 관리자가 보지 못한 새 신고까지 처리되기 때문이다.
- 한 요청에 묶는 수는 50건까지다. 상세 응답의 `samePending`도 50건까지라 화면이 보낼 수 있는 수와 같다.

## 가정

- 같은 회원의 같은 대상 대기 신고는 하나다(`ux_reports_pending`). 그래서 `samePending`의 신고자는 모두 다르다.
- 같은 대상의 신고는 대상 작성자가 같다. 처리자가 글 작성자인지는 이 신고에서 본 것으로 충분하다.
- 같은 대상 조회는 `ix_reports_target_reporter(target_type, target_id, reporter_id, id DESC)`의 앞 두 열로 읽는다.

## 참고

- 처리 순서(글 숨김을 먼저 쓰고 신고를 갱신)는 회원 하드 삭제와의 잠금 순서를 맞추기 위한 것이다([#92-S11](report-management.md)). 묶은 신고도 숨김 뒤에 갱신하고, 두 처리가 서로 다른 순서로 신고 행을 잠그지 않게 신고 ID 오름차순으로 갱신한다.
