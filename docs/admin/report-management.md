# 관리자 신고 관리 계획

관련 이슈: [#92](https://github.com/likelion-backendschool-9th/pawmento/issues/92). 신고 데이터와 관리자 API는 `report` 도메인이 맡는다([report README](../report/README.md#정한-것)). 담당 기준은 [관리자](README.md), [회의의 담당 분배](../meetings/2026-11-16.md#참석-및-담당)를 따른다. community의 기존 글 계약은 [post.md](../community/post.md), #21·#84다.

## 한눈에

- 끝나면: 관리자가 `GET /api/v1/admin/reports/{reportId}`로 신고 당시 내용과 현재 대상 상태를 비교하고, `PATCH /api/v1/admin/reports/{reportId}`로 신고를 처리(RESOLVED)하거나 기각(DISMISSED)한다. 처리하면 공개 글이 같은 트랜잭션에서 숨겨지고, 중복 처리나 숨김 실패에서는 신고와 글이 그대로 남는다.
- 목록(#92-R1)은 #313에서 연결했다. 이번 계획은 상세(#92-R2)와 처리·기각(#92-R3)의 남은 결정, 담당, 작업 순서를 정한다. 계약은 아래 Q1~Q6을 그대로 쓰고, 구현에서 정하는 세부는 [상세·처리 구현 계약](#상세처리-구현-계약-92-r2r3)에 둔다.
- 결정 필요: 없음. 리뷰에서 물은 community 입력 포트 ②(Q7)와 재신고 고유 인덱스(Q8)는 community·신고 접수 담당이 동의해 [정한 것](#정한-것)으로 옮겼다.
- 규모: 구현 PR 2개(상세 → 처리·기각). 관리자 화면은 #745·#746에서 따로 연결한다.

## 신고 목록 계약 (#92-R1)

[community의 목록 제안](https://github.com/likelion-backendschool-9th/pawmento/issues/92#issuecomment-7000963694)에 관리자 담당이 동의하는 범위다. 상세·처리·숨김은 목록 연결과 별도 작업으로 진행한다.

### 목록에서 채택하는 계약

- 경로: `GET /api/v1/admin/reports`. `status` 생략 시 PENDING, reportId 내림차순, `size` 생략 시20·허용 범위1~50이다. `status`는 PENDING/RESOLVED/DISMISSED만 허용한다.
- 커서는 마지막으로 반환한 `reportId`의 양의 10진수 Long 문자열이다. 첫 요청은 `cursor`를 생략하며, 다음 조회는 같은 상태 필터에서 `reportId < cursor`를 적용한다. 응답은 `items`와 `nextCursor`를 제공한다. 더 조회할 항목이 있을 때만 마지막 반환 항목의 ID를 `nextCursor`로 쓰며, 마지막 페이지·빈 목록은 `nextCursor: null`이다. 커서 ID의 실제 존재는 요구하지 않는다. (고침 #92: PR #152 리뷰에 따라 admin이 커서·종료 표현 결정)
- `status`·`size`·`cursor`는 admin 웹 어댑터가 검증한다. 명시한 빈 값, 허용되지 않은 상태(소문자 포함), 정수가 아닌 size/cursor, 범위 밖 size, 0 이하·Long 범위 초과 cursor는 거절한다. 웹 전용 `InvalidReportListRequestException`을 `RuleViolationException` 하위로 두어 공통 응답400 `VALIDATION`으로 변환한다. 안내 문구는 각각 `status는 PENDING, RESOLVED, DISMISSED 중 하나여야 해요.`, `size는 1 이상 50 이하의 정수여야 해요.`, `cursor는 양의 정수 신고 ID여야 해요.`로 정한다. MVC 기본 타입 변환 오류로 빠져 공통 응답을 우회하지 않도록 문자열 입력부터 검증한다. (고침 #92: 입력 오류는 admin 책임으로 결정)
- 항목은 `reportId`, `targetType`, `targetId`, `status`, `reasonType`, `createdAt`, `snapshotTitle`, `snapshotExpired`, `targetState`다. 사유 요약은 `reasonType`으로 대신하며 `targetType`은 지금 POST만, `targetState`는 VISIBLE/HIDDEN/DELETED/MISSING이다. MISSING은 대상 조회 결과에 그 대상이 없을 때이며, 그 신고 행과 스냅샷 값은 목록에 그대로 두고 페이지 크기·커서는 신고 ID 기준을 유지한다. (고침 #112: report 도메인 분리와 대상 일반화, [합의](https://github.com/likelion-backendschool-9th/pawmento/issues/92#issuecomment-7182002811))
- 목록 입력 포트 결과(`ListReportItemResult`)에 신고 상태(PENDING/RESOLVED/DISMISSED), 사유(SPAM/ABUSE/HARMFUL/MISINFO/PRIVACY/OTHER), 대상 종류(POST), 대상 상태(VISIBLE/HIDDEN/DELETED/MISSING)의 enum을 두고, `ListReportsService`가 `FindReportPagePort` 결과를 명시적으로 변환한다. report 도메인 enum을 입력 포트나 웹 응답에 직접 노출하지 않는다. (고침 #112: admin application·outbound 어댑터 대신 report 패키지 안에서 변환) 알 수 없는 제공 값은 기본값이나 사용자 입력400으로 바꾸지 않고 내부 계약 오류로 실패시킨다. 현재 항목 모델의 String 교체와 변환 검사는 실제 포트 연결 작업에 포함한다.
- 만료 전에는 `snapshotExpired: false`와 신고 당시 제목을 반환한다. 만료 후에도 신고 행을 목록에 유지하며 `snapshotExpired: true`와 `snapshotTitle: null`을 반환한다. `snapshotExpired`는 JSON boolean이며 제목의 null 여부로 추론하지 않는다. #112가 `FindReportPagePort.Item`에 제공하는 값을 관리자 목록 응답으로 전달한다. ([담당자 답변](https://github.com/likelion-backendschool-9th/pawmento/pull/173#issuecomment-7120572008))
- `createdAt`의 HTTP 표현은 UTC ISO-8601 문자열(예: `2026-11-21T00:00:00Z`)이다. 목록 연결 시 `@WebMvcTest`에서 Spring 응답 설정으로 9개 필드와 날짜의 고정 기대값을 검사한다. 현재 기본 `JsonMapper` 단위 검사는 항목 매핑만 확인하며 HTTP 형식 검증을 대신하지 않는다.
- 사유 상세 전문·신고자/작성자 ID·현재 본문·회원 개인정보를 목록에 추가하지 않는다. 상세 계약에서 따로 다룬다.
- #112가 신고 저장과 운영 목록의 실제 조회 구현을 제공하고, #152의 목록 파일 16개를 `community`에서 `report` 패키지로 옮기며 결과·응답 필드를 위 9개로 바꾼다. 이동 파일과 계약 변경은 #112의 목록 PR에 적고 관리자 담당이 리뷰한다. 관리자 쪽에서는 옮겨진 목록 입력 포트·서비스·웹 기반의 HTTP 연결과 응답 검사를 맡는다. (고침 #112: 패키지 이동을 #112 구현 PR에 포함)
- 접수 규칙 초안에 관리자 측 이견은 없다. 스냅샷 저장과 보존은 아래 Q4 계약을 따르며 접수 구현은 #112에서 `report` 도메인에 진행한다.

## 상세·처리 계약 (#92-R2·R3)

[community 담당 답변](https://github.com/likelion-backendschool-9th/pawmento/pull/173#issuecomment-7120151197)을 반영한다. 리스트의 필터·정렬·커서·9개 필드는 위 계약을 기준으로 한다.

### Q4 — 접수 스냅샷과 운영 상세

- #112의 접수 트랜잭션에서 글 한 행을 읽어 `snapshot_title`, `snapshot_body`, `snapshot_category_code`, `snapshot_target_version`과 대상 작성자 ID `target_author_id`를 함께 저장한다. 캡처 시각은 `created_at`과 같다. 상세의 `authorId`와 작성자 본인 처리 판정은 `target_author_id`를 사용하므로, 대상 행을 찾을 수 없어도 작성자 ID가 남는다. (고침 #112: 대상 행 없는 신고에서도 작성자 확인, PR #276 리뷰) 신고 전용 데이터에 닉네임·이메일·연락처·IP·요청 헤더를 복제하지 않는다.
- 상세는 `reportId`, `targetType`, `targetId`, `reporterId`, `authorId`, `status`, `reasonType`, `reasonDetail`, `createdAt`, 신고 `version`, `snapshot`(당시 `title`(제목 없는 대상은 null), `body`, `targetVersion`, 글이면 `categoryCode`, 신고 당시 이미지 `images`(고침 #865: [신고 당시 이미지](report-snapshot-images.md#865-r1-상세에-신고-당시-이미지-목록-싣기))), 현재 `targetState`와 `targetVersion`을 반환한다. 현재 대상을 찾을 수 없으면 `targetState: MISSING`, `targetVersion: null`이다. (고침 #112: 대상 일반화) 처리 뒤에는 `processedBy`, `processedAt`, `resolutionNote`를 반환한다. 신고자·작성자 정보는 내부 ID까지만 제공하고, 판단 자료는 신고 당시 내용으로 한정한다.
- 작성자가 삭제한 글의 만료 전 스냅샷은 유지하고 현재 상태를 DELETED로 표시한다. 공개 상세는 404다. 작성자가 회원 탈퇴하고 30일 보관이 끝나면 글 행까지 지워지고(현재 상태 `MISSING`), 처리 대기 여부와 상관없이 스냅샷(제목·본문·이미지 참조)을 지우고 `snapshot_cleared_at`을 적는다. 신고 행과 `target_author_id`·`snapshot_target_version`은 유지한다([회원 탈퇴](../member/withdrawal.md) Q6·#155-S29, [#511](https://github.com/likelion-backendschool-9th/pawmento/issues/511)).
- RESOLVED 또는 DISMISSED 처리 시점부터 1년이 지나면 `snapshot_title`, `snapshot_body`, `reason_detail`을 지운다. 신고 행과 재신고 판정에 쓰는 `snapshot_target_version`, 작성자 본인 판정에 쓰는 `target_author_id`는 유지한다. (고침 #112: 컬럼 이름 통일) PENDING은 처리 전에 정리하지 않는다. 다만 작성자 탈퇴 30일 뒤 지우는 경우(위의 탈퇴 규칙)는 PENDING도 정리하고, 관리자는 대상 없음으로 처리한다 (고침 #511). 만료 상세는 `snapshot: null`, `snapshotExpired: true`로 반환한다. 정리 작업은 첫 만료 전에 별도 PR로 진행한다.
- 만료된 신고는 목록에도 남고, 위 목록 계약에 따라 `snapshotTitle: null`과 `snapshotExpired: true`를 반환한다.

### Q3·Q5 — 처리·기각과 게시글 숨김

- PENDING 신고 한 건을 RESOLVED 또는 DISMISSED로 바꾼다. 대상 작성자(`target_author_id`)나 신고자 본인이 처리하면 403이다. 같은 글의 다른 PENDING 신고는 유지한다. 처리자 ID는 인증된 회원으로, 시각은 서버에서 정한다.
- 처리·기각 메모는 Post와 같은 JavaScript `trim()` 기준으로 앞뒤 공백을 제거한 뒤 1~500자다. 웹과 신고 도메인에서 같은 규칙과 문구를 적용한다. 메모는 신고 행에 저장하고 관리자 상세에서만 반환한다.
- RESOLVED는 공개 글 숨김과 한 트랜잭션에서 저장한다. 이미 숨기거나 삭제한 글과 찾을 수 없는(MISSING) 대상은 신고만 처리하며, DISMISSED도 글을 변경하지 않는다. 상태는 삭제 시각이 있으면 DELETED, 다음으로 숨김 시각이 있으면 HIDDEN, 나머지는 VISIBLE이고, 대상 조회 결과에 없으면 MISSING이다. 숨김은 `report`가 community의 숨김 입력 포트를 같은 트랜잭션에서 불러 함께 성공하거나 함께 롤백한다. (고침 #112: report 도메인 분리)
- 신고의 기대 버전 조건부 갱신과 게시글의 버전 증가를 적용하고 저장을 flush한다. 어느 쪽이든 버전 충돌로 실패하면 전체를 롤백한다. 기대 버전 불일치, 처리 완료 후 재요청, 숨김 중 글 버전 충돌은 409로 응답하며 관리자는 최신 상세를 다시 조회한다.
- 숨긴 글은 공개 목록에서 제외하고, 상세는 비로그인·비작성자에게 404를 반환한다. 로그인한 작성자에게는 200과 `hidden: true`, 제목, “운영 정책에 따라 숨겨진 글이에요.”만 반환한다. 작성자 수정은 409, 소프트 삭제는 허용, 신고 접수는 404다. 숨김 해제·이의 제기·내 글 목록은 첫 버전 범위 밖이다. (고침 #92: 범위 밖인 것은 숨긴 글만 모아 보는 새 목록이다. 이미 있는 작성자별 글 목록은 숨긴 글을 막는다, [community에 요청하는 입력 포트](#community에-요청하는-입력-포트))

### Q1·Q6 — 제공과 연결 범위

- 목록은 #112의 실제 조회 구현을 먼저 확인하고, 관리자 쪽에서 목록 웹 경계와 통합 검사를 연결한다.
- 상세는 community 담당이 `report`의 출력 포트 `FindReportDetailPort.find(reportId) → Optional<Detail>`와 조회 어댑터, 현재 대상 상태·버전을 대상 도메인 입력 포트로 읽는 어댑터를 제공한다. 관리자 쪽에서는 `report` 패키지의 입력 포트·서비스·웹 응답을 연결한다. (고침 #112: 제공 위치를 report로) (고침 #92: report 쪽 상세 조회는 관리자 담당이 구현, [담당](#담당))
- 처리는 community 담당이 `report`의 `DecideReportUseCase.decide(DecideReportCommand)`와 신고 저장, community의 글 숨김 입력 포트를 함께 제공한다. (고침 #112: 처리 유스케이스를 report로) 명령은 신고 ID, 기대 버전, 인증된 처리자 ID, 결정, 메모를 받는다. 관리자 쪽에서는 웹 요청·응답·입력 검증을 연결한다. community 담당이 게시글 조회·숨김·수정·삭제 회귀와 DB 원자성을 검증하고, 관리자 쪽은 실제 HTTP 권한과 응답 매핑을 검증한다. (고침 #92: report 쪽 처리 유스케이스·저장과 원자성 검사는 관리자 담당이 구현하고, community는 숨김 입력 포트와 글 쪽 회귀를 맡는다, [담당](#담당))
- 연결 전에는 제공될 실제 타입·파일을 대조한다. 공용 검사나 다른 담당 파일은 변경 범위를 해당 소유자와 맞춘다.

### Q2 — member 담당이 결정한 권한 계약

[member 담당자의 Q2 답변](https://github.com/likelion-backendschool-9th/pawmento/pull/93#issuecomment-6974395331)을 따른다. **아래는 관리자 담당이 새로 정한 계정 정책이 아니다.**

- 역할은 DB `member.role`의 USER/ADMIN이고, 로그인 시 JWT `role` 클레임을 `ROLE_ADMIN`으로 변환한다. 관리자는 `hasRole("ADMIN")`으로 판정하고 처리자 ID는 기존 `@LoginMember Long memberId`로 받는다.
- 로컬·소셜 가입은 USER만 허용하며 역할 변경 API는 만들지 않는다. DB 접근 권한이 있는 운영자가 가입된 대상 계정의 역할을 쿼리로 부여·회수한다. 이메일은 소문자로 조회하고 변경자·시각·대상을 팀 채널에 남긴다. 계정 생성/역할 부여 작업은 member 담당 책임으로 두며 이번 계획에서는 쿼리를 실행하지 않는다.
- 권한 부여 후 로그아웃/재로그인으로 새 토큰에 반영한다. 토큰 수명은 1시간, 리프레시 토큰은 없으며 **회수 전 발급된 ADMIN 토큰은 만료까지 최대 1시간 유효할 수 있다는 MVP 지연 정책**을 따른다. 즉시 회수 기능을 admin에서 임의 추가하지 않는다.
- 관리자 경로는 `/api/v1/admin/**`, 신고 컨트롤러는 `@RequestMapping("/admin/reports")`다. `/api/v1`은 WebConfig가 붙인다. 메서드·요청/응답 필드는 Q5에서 별도 확인한다.
- member 담당이 먼저 `global/security/SecurityConfig.java`의 `anyRequest()` 앞에 관리자 matcher 한 줄을 추가하고, 비로그인401·USER403·ADMIN 필터 통과 및 #14-S8 요청 검사를 작은 선행 PR로 제공한다. `docs/member/auth-base.md`의 판정·부여/회수·갱신 정책도 member 담당이 작성한다. 컨트롤러별 `@PreAuthorize` 방식으로 변경하지 않는다.
- admin은 **선행 보안 PR 번호·머지와 검사 통과를 확인한 뒤** 위 경로에서 기능을 제공하며, 자체 SecurityConfig/계정·역할 코드를 수정하지 않는다. 선행 보안 검사의 ADMIN 통과는 관리자 업무 컨트롤러의 성공 응답 검증과 구분하고, 새 API의 실제 요청 검사는 S4에서 확인한다.

## 상세·처리 구현 계약 (#92-R2·R3)

위 Q1~Q6을 구현할 때 정하는 세부다. (고침 #92: 상세·처리 착수 전 담당과 저장 구조 확정)

### 담당

- report 패키지의 상세 조회, 처리 저장, 입력 포트·서비스·웹은 관리자 담당이 만든다. Q1·Q6에서 community 담당이 제공하기로 했던 `FindReportDetailPort`, `DecideReportUseCase`, 신고 저장의 처리 부분도 여기에 들어간다. report 접수 코드를 고치는 곳(재신고 고유 인덱스의 409 변환)은 신고 접수 담당의 리뷰를 받는다.
- community의 글 상태·버전 조회와 숨김 입력 포트, 숨긴 글의 공개·작성자 동작은 community 담당이 별도 이슈([#864](https://github.com/likelion-backendschool-9th/pawmento/issues/864))에서 만든다. report는 그 입력 포트를 `adapter/out/post` 어댑터로만 부르고 community 파일을 고치지 않는다.

### community에 요청하는 입력 포트

이름은 제안이고 community 담당이 정한다.

① 글 상태에 버전 — 상세 PR의 선행 (community 담당 동의, PR #863 리뷰)
- `ListPostStatesUseCase`의 결과(`PostStateResult`)에 현재 글 `version`을 더한다. 지운 글도 행이 있으면 지금처럼 돌려준다. 상세의 `targetVersion`이 이 값이다.

② 숨김 — 처리 PR의 선행
- `PostStateResult.State`에 `HIDDEN`을 더한다. 상태는 삭제 시각이 있으면 DELETED, 다음으로 숨김 시각이 있으면 HIDDEN, 나머지는 VISIBLE이다(Q3·Q5).
- 숨김 입력 포트(예: `HidePostForReportUseCase.hide(postId, expectedVersion)`)는 반환값이 없고(`void`), 부르는 쪽 트랜잭션에 참여한다. 공개 글이면 지금 글 버전이 `expectedVersion`과 같을 때만 숨김 시각을 쓰고 글 버전을 1 올려 flush한다. 버전이 다르거나(관리자가 상세를 본 뒤 작성자가 고침) 쓰는 중에 작성자 수정과 겹치면 409로 바뀌는 예외를 던진다. 이미 숨겼거나 지운 글과 행이 없는 글은 버전을 보지 않고 아무것도 바꾸지 않는다. (고침 #92: PR #863 리뷰, 관리자가 보지 못한 수정본을 숨기지 않게 하고 쓰지 않는 반환값을 없앰)
- 숨긴 글의 공개 목록 제외, 상세 404와 작성자 안내, 작성자 수정 409와 삭제 허용, 신고 접수 404(Q3·Q5, #92-S9)는 community가 구현하고 검사한다.
- 숨긴 글의 댓글과 첨부도 막는다. 지금 댓글 작성·목록과 첨부 이미지 조회는 글의 삭제 여부만 본다. (고침 #92: PR #863 리뷰)
  - 댓글 목록과 댓글 작성은 작성자를 포함해 모두 404다. 작성자 상세도 제목과 숨김 안내만 보여 주기 때문이다.
  - 첨부 이미지 조회(원본·썸네일)도 작성자를 포함해 모두 404다. 신고 당시 이미지를 관리자가 보는 경로는 #865에서 따로 만든다.
  - 이미 달린 댓글은 그 댓글 작성자가 지울 수 있고, 고치면 404다. 글 작성자의 수정 409·삭제 허용과 같은 방향이다.
  - 작성자별 글 목록(`GET /posts?authorId=`)에서 숨긴 글은 비작성자에게 빠진다. 작성자 본인 목록에는 남기되, 상세와 같이 제목과 숨김 표시만 주고 본문 미리보기·첫 첨부 id·댓글 수는 주지 않는다. 작성자가 숨긴 글을 찾아 지울 수 있어야 하기 때문이다. (고침 #92: PR #863 리뷰, 이 목록도 `deleted_at`만 보고 숨긴 글 내용을 돌려줌)
  - 작성자별 목록의 게시물 수(`totalCount`)도 같은 기준으로 센다. 비작성자에게는 숨긴 글을 빼고 세고, `media` 필터를 준 수(#361-S15)도 마찬가지다. 첫 페이지의 게시물 수와 실제로 보이는 글 수가 어긋나지 않게 하기 위해서다. (고침 #92: PR #863 리뷰)

### 상세 응답

`GET /api/v1/admin/reports/{reportId}`는 Q4의 필드를 아래 모양으로 돌려준다. 처리 전·후 모양이 같고, 처리 전에는 처리 필드 셋이 null이다. 시각은 목록처럼 UTC ISO-8601 문자열이다.

```json
{
  "reportId": 101, "targetType": "POST", "targetId": 7, "reporterId": 12, "authorId": 3,
  "status": "RESOLVED", "reasonType": "OTHER", "reasonDetail": "광고 링크가 반복돼요",
  "createdAt": "2026-12-05T05:00:00Z", "version": 1,
  "snapshotExpired": false,
  "snapshot": { "title": "신고 당시 제목", "body": "신고 당시 본문", "categoryCode": "FREE", "targetVersion": 2,
    "images": [{ "assetId": 11, "contentUrl": "/api/v1/admin/reports/101/images/11/content",
      "thumbnailUrl": "/api/v1/admin/reports/101/images/11/thumbnail" }] },
  "targetState": "HIDDEN", "targetVersion": 4,
  "processedBy": 1, "processedAt": "2026-12-08T01:00:00Z", "resolutionNote": "광고 글 확인"
}
```

- `snapshotExpired`는 목록과 같이 `snapshot_cleared_at`이 있을 때 true이고, 그때 `snapshot`은 null이다. 1년 정리 뒤에는 `reasonDetail`도 null이다.
- 현재 대상이 없으면 `targetState: MISSING`, `targetVersion: null`이다. 상세의 대상 상태도 목록과 같은 출력 포트(`FindTargetStatesPort`)로 읽고, 그 결과에 버전을 더한다.
- 처리 필드 셋의 저장 컬럼은 처리·기각 PR에서 더한다. 그 전까지 상세는 키를 두고 값은 늘 null로 돌려준다. (고침 #92: 상세 PR을 먼저 올림)
- 상세도 집계와 같이 요청마다 `CheckReportAdminAccessPort`로 지금 DB 역할을 본다. 토큰이 ADMIN이어도 역할을 회수했으면 403 `FORBIDDEN`과 `관리자만 신고를 조회할 수 있어요.`다. 집계와 같은 예외를 쓰므로 집계의 문구도 이 문구로 바꿨다(이전 `관리자만 신고 집계를 조회할 수 있어요.`). (고침 #92: 상세 구현)
- 없는 신고는 404 `NOT_FOUND`와 `신고를 찾을 수 없어요.`다. (고침 #92: 상세 구현)

### 처리 저장과 순서

- `reports`에 `processed_by`(처리한 관리자 id, FK 없음), `processed_at`(서버 시각, 마이크로초), `resolution_note`(앞뒤 공백을 지운 메모, 500자)를 더한다. 처리 API는 RESOLVED·DISMISSED로 바꿀 때 셋을 늘 함께 쓴다. CHECK 제약(`ck_reports_processed_fields`)은 셋이 함께 비거나 함께 있는지와 PENDING이면 비어 있는지만 본다. 처리 API가 생기기 전 DB에서 바꾼 RESOLVED·DISMISSED 행은 셋이 비어 있는데, 처리한 행에 셋을 요구하면 그 행의 보관본을 비우는 하드 삭제 갱신이 제약에 걸려 롤백되기 때문이다. 제약은 `db/report-schema.sql`에 더하고, 이미 있으면 건너뛴다. 처음 건 `ck_reports_processed`는 같은 파일에서 지운다. (고침 #92: #970 리뷰) 제약은 `NOT VALID`로 걸어 새로 쓰는 행만 검사한다. 서버에 이미 있는 행 때문에 서버가 뜨지 않는 일을 막기 위해서다. 컬럼은 ddl-auto update가 더한다. (고침 #92: 처리 구현)
- 처리 메모는 신고 설명과 같은 `TextTrim` 기준으로 앞뒤 공백을 지운 뒤 1~500자다. NUL과 짝이 없는 서로게이트는 신고 설명처럼 거절한다. 문구는 `처리 메모는 1~500자로 입력해 주세요.`와 `메모에 쓸 수 없는 문자가 있어요.`다.
- 처리 서비스는 한 트랜잭션에서 아래 순서로 본다.
  1. 요청한 회원이 지금 ADMIN인지 DB 역할로 확인한다. 집계 API와 같은 `CheckReportAdminAccessPort`다. 아니면 403.
  2. `resolution`과 메모를 검사한다. 틀리면 신고를 읽기 전에 400이다. (고침 #92: 처리 구현)
  3. 신고를 읽는다. 없으면 404.
  4. 처리자가 신고자이거나 `target_author_id`면 403이다. 신고 상태와 상관없이 먼저 본다. 문구는 `본인이 신고했거나 본인 글에 대한 신고는 처리할 수 없어요.`다.
  5. 상태가 PENDING이 아니거나 기대 버전이 다르면 409다. 문구는 `이미 처리됐거나 다른 관리자가 먼저 바꾼 신고예요. 다시 불러와 주세요.`다.
  6. RESOLVED면 대상 상태와 상관없이 community 숨김 입력 포트를 요청의 `targetVersion`과 함께 부른다. 공개 글만 숨기고 나머지는 그대로 두는 판단은 community가 한다. 숨김이 409로 실패하면 예외가 그대로 올라가 트랜잭션 전체가 롤백된다. DISMISSED는 숨김 포트를 부르지 않는다. 숨김 호출은 report의 `HideReportTargetPort`와 그 어댑터 `PostHideAdapter`가 맡는다. 상세 조회용 `PostReportTargetAdapter`와 그 테스트는 바꾸지 않으려고 어댑터를 나눴다. (고침 #92: 처리 구현)
  7. `id`, 기대 `version`, `status = 'PENDING'`이 모두 맞을 때만 상태·처리자·시각·메모를 쓰고 `version`을 1 올리는 조건부 갱신을 한다. 바뀐 행이 없으면 그 사이 다른 처리가 커밋된 것이라 409이고 숨김도 롤백된다.
  - 숨김(6)을 신고 갱신(7)보다 먼저 한다. 회원 하드 삭제는 글을 먼저 잠가 지우고 같은 신고의 보관본을 갱신한다. 처리가 신고를 먼저 잠그면 두 트랜잭션이 서로의 다음 행을 기다려 PostgreSQL이 한쪽을 교착 상태로 중단한다. 글 → 신고로 순서를 맞추면 늦은 쪽이 기다렸다가 진행한다. 숨김 포트는 저장 직후 flush해 그 자리에서 글 행을 잠근다. (고침 #92: #970 리뷰, #92-S11)
  8. 갱신한 상세를 다시 읽어 200으로 돌려준다.

### 처리 요청

```http
PATCH /api/v1/admin/reports/101
{"resolution": "RESOLVED", "version": 0, "targetVersion": 3, "note": "광고 글 확인"}
```

- `resolution`은 `RESOLVED`나 `DISMISSED`만 받는다. 문구는 `resolution은 RESOLVED 또는 DISMISSED여야 해요.`다.
- `version`은 0 이상의 JSON 정수다. 문자열이나 소수는 받지 않는다(접수 요청 `CreateReportRequest`의 `JsonLongOnly`와 같음). 문구는 `version은 0 이상의 정수여야 해요.`다. (고침 #92: PR #863 리뷰, 목록 요청이 아니라 접수 요청)
- `targetVersion`은 관리자가 상세에서 본 현재 대상 버전이다. 0 이상의 JSON 정수이거나, 상세가 `MISSING`이라 버전이 없으면 `null`이다. 빠뜨리면 null과 같다. 빠뜨린 채 공개 글을 RESOLVED로 처리하면 버전이 달라 409로 실패한다. 숨김 포트에 넘기는 것은 RESOLVED뿐이다. 문구는 `targetVersion은 0 이상의 정수이거나 null이어야 해요.`다. (고침 #92: PR #863 리뷰)
- `note`는 JSON 문자열이고 규칙은 위 처리 메모와 같다.
- 경로의 `reportId`는 상세·처리 모두 양의 Long이다. 아니면 400 `VALIDATION`과 `reportId는 양의 정수 신고 ID여야 해요.`다.

## 운영 응답과 대상 데이터의 경계

- 목록과 상세는 같은 신고를 조회하더라도 응답의 허용 필드를 각각 지킨다. 목록에는 신고 사유 상세, 본문, 내부 회원 ID를 추가하지 않는다.
- 일반 공개 게시글 조회의 삭제·숨김 정책과 관리자 신고 조회의 스냅샷 열람은 각각의 경로에서 검사한다. 신고 상세용으로 일반 공개 조회 필터를 완화하지 않는다.
- 제공 순서는 #112 접수·목록 조회 → 관리자 목록 연결 → report 상세 조회 포트 → 관리자 상세 연결 → report 처리와 community 숨김 → 관리자 처리 연결이다.

## 기존 백엔드 연동에서 적용할 기준

[다이어리 텍스트 CRUD 계획](../diary/basic-crud.md)과 #89의 책임 분리를 참고한다. 이는 신고 데이터 소유권·ADMIN 권한·API가 합의됐다는 뜻이 아니다.

- **업무 정책과 웹 형식을 구분한다.** 신고 상태 전이·처리 가능 여부는 합의된 도메인/애플리케이션에서 판단하고, JSON 타입·쿼리 형식은 웹 경계에서 검사한다. 웹에서만 막는 업무 정책은 입력 포트 직접 호출로 우회될 수 있으므로 서비스/도메인 검사와 직접 호출 회귀를 함께 둔다. 웹 DTO·JSON·HTTP 상태를 핵심 계층에 넘기지 않는다.
- **기술 예외를 좁게 변환하고 원인을 보존한다.** 같은 입력/충돌 응답을 유지하더라도 기존 throwable을 cause로 연결한다. Q1·Q5에서 정한 실제 DB 제약·조건부 쓰기의 실패만 합의된 애플리케이션 예외로 변환하며 모든 `DataIntegrityViolationException`을 신고 미존재/충돌로 포장하지 않는다. 다른 FK·CHECK 오류까지 정상 업무 거절로 오인하지 않는 검사도 둔다. #89의 diary FK 이름·pet 삭제 예외는 신고 기능에 복사하지 않는다.
- **경합과 원자성은 커밋 뒤 결과로 확인한다.** S6·S8에서 실제 PostgreSQL의 별도 연결/트랜잭션, latch/barrier로 경합 순서를 제어하고, 성공 응답·실패 응답과 새 트랜잭션에서 조회한 최종 상태를 함께 확인한다. 단순 순차 호출·mock 예외 발생만으로 실제 DB 경합/전체 롤백이 검증됐다고 표시하지 않는다. Q6에서 합의한 테스트만 보완한다.
- **기존 연동의 범위를 넘지 않는다.** #89는 diary와 pet의 기록 존재/삭제 제한을 연결했다. 신고 저장소·글 숨김·삭제 원문 조회·관리자 보안을 제공하는 계약이 아니므로 관리자 기능의 선행 조건을 완료 처리하지 않는다. Q1~Q6과 범위 밖 항목을 그대로 유지한다.

## API 계약

기존 WebConfig의 `/api/v1` 접두어와 관리자 경로 보호를 사용한다.

- `GET /api/v1/admin/reports`는 200과 기존 목록 계약의 페이지를 반환한다.
- `GET /api/v1/admin/reports/{reportId}`는 200과 Q4의 상세를 반환한다. 없는 신고는 404다.
- `PATCH /api/v1/admin/reports/{reportId}`의 웹 요청은 `resolution`, `version`, `targetVersion`, `note`를 받아 처리 명령에 매핑한다. 처리자는 인증에서 얻는다. 성공하면 변경 뒤 상세를 200으로 반환한다. 미존재는 404, 인증·권한 위반은 401·403, 입력 오류는 400, 처리 충돌은 409다. (고침 #92: 요청 필드 이름 확정, [처리 요청](#처리-요청))

## 1. 권한 있는 운영자의 신고 목록 (#92-R1)

합의된 관리자만 상태별 신고 목록과 페이지 경계를 확인한다. 목록 필드·기본 상태·정렬·크기는 현재 작업 단위의 채택한 계약을 따른다. 커서·종료 표현·입력 오류는 위 admin 목록 계약을 따른다.

#92-S1 정상·경계: 목록 [테스트]
- Given ADMIN 운영자 A와 PENDING 신고21건(reportId 1~21), 더 큰 reportId의 RESOLVED 신고22와 DISMISSED 신고23이 함께 있다
- When A가 **status와 size를 생략**해 첫 목록을 조회하고, 응답의 다음 커서를 사용해 **status와 size를 계속 생략**한 다음 목록을 조회한다
- Then 첫 페이지는 PENDING ID21~2의20건, 다음 페이지는 PENDING ID1의1건으로 중복 없이 내림차순으로 보인다. ID22·23은 두 페이지 모두 제외돼야 하며 다른 상태의 신고가 페이지 크기를 차지하지 않는다 (고침 #92: 기본 PENDING 필터 누락을 검출하는 다른 상태·상위 ID 데이터 추가)
- Then 조건에 맞는 신고가 없으면 200·빈 목록이며 Q4에서 허용하지 않은 개인정보는 포함되지 않는다
- 첫 페이지의 nextCursor는 "2", 마지막 페이지와 빈 목록은 null이다. size=1/50과 cursor ID가 존재하지 않아도 배타적 ID 경계로 조회되는 경우를 확인한다. 잘못된 status/size/cursor는 위 admin 계약의400 VALIDATION·안내 문구로 확인한다 (고침 #92: 커서 경계·종료·오류 기대값 구체화)
- 목록 연결 시 enum 변환과 허용되지 않은 제공 값의 실패를 검사하고, `@WebMvcTest`에서 실제 HTTP 항목의 9개 필드와 createdAt의 UTC ISO-8601 고정 기대값을 확인한다. 기본 JsonMapper 단위 검사만으로 HTTP 검사를 완료 처리하지 않는다
- 목록 항목은 reportId/targetType/targetId/status/reasonType/createdAt/snapshotTitle/snapshotExpired/targetState만 매핑하며 사유 상세·신고자/작성자 ID·본문·회원 개인정보를 반환하지 않는다 (고침 #92: 만료 표시 필드 채택)
- 처리된 신고를 조회할 때 만료 전에는 `snapshotExpired: false`와 제목을, 만료 후에는 같은 신고 행에서 `snapshotExpired: true`와 명시적인 `snapshotTitle: null`을 반환한다. 필드 타입은 JSON boolean이고 상태 필터·정렬·커서 계약은 유지한다. (고침 #92: 스냅샷 만료 경계 반영)

## 2. 신고와 대상 내용의 운영 조회 (#92-R2)

관리자는 허용된 신고 상세와 Q4가 정한 시점·범위의 대상 내용을 확인한다.

#92-S2 정상: 상세와 삭제된 대상 [테스트]
- 접수 뒤 수정되거나 삭제된 글의 신고를 관리자가 조회하면 접수 스냅샷과 현재 상태·버전을 구분해 반환한다. 작성자 탈퇴 보관(30일) 동안은 내부 ID와 스냅샷을 유지하고, 그 뒤에는 스냅샷을 지우고 내부 ID는 유지한다(#511). 대상 글이 삭제됐으면 현재 상태는 DELETED이고 공개 상세는 404다. (고침 #92: 담당자 답변으로 상세 반환 범위 확정)
- 대상 행을 찾을 수 없는 신고는 상세가 200이고 스냅샷·`authorId`(접수 때 저장한 값)를 그대로 반환하며, `targetState: MISSING`, `targetVersion: null`이다. 소프트 삭제된 DELETED와 구분한다. (고침 #112: PR #276 리뷰)
- 접수 뒤 글이 수정되면 `snapshot.targetVersion`과 현재 `targetVersion`이 다르게 보인다. 처리된 신고는 `processedBy`·`processedAt`·`resolutionNote`를 함께 돌려준다. (고침 #92: [상세 응답](#상세-응답) 모양 확정)
- 처리한 지 1년이 지난 신고의 정리 작업은 제목·본문·사유 상세를 지우고 재신고에 필요한 스냅샷 게시글 버전을 보존한다. 만료 상세는 `snapshot: null`, `snapshotExpired: true`이며 PENDING은 정리되지 않는다(작성자 탈퇴 30일 뒤 정리는 예외, #511). 실제 정리 작업은 별도 PR에서 검증한다.

## 3. 처리·기각과 원본 보호 (#92-R3)

운영자는 허용된 상태 전이만 수행하고, 서버가 처리자·시각·버전을 기록한다. 게시글 조치는 Q3가 허용한 경우에만 포함한다.

#92-S3 정상: 처리·기각 [테스트]
- Given 승인된 상태 모델에서 신고 101은 PENDING·version0이고 A는 ADMIN이다
- When A가 RESOLVED 또는 DISMISSED와 기대 버전0을 보낸다
- Then 합의된 최종 상태와 새 버전 1을 반환하고, `processed_by`에 A, `processed_at`에 서버 시각, `resolution_note`에 메모를 저장한다 (고침 #92: 처리 컬럼 확정)
- Then 클라이언트가 보낸 다른 처리자·임의 시각은 권한/감사 근거로 사용하지 않는다
- MISSING 대상의 신고는 RESOLVED·DISMISSED 모두 신고만 처리되고 200이며, 커밋 뒤 대상은 여전히 없고 다른 데이터는 바뀌지 않는다. 접수 때 저장한 작성자 본인이 처리하면 403이다. (고침 #112: PR #276 리뷰) (고침 #92: PR #863 리뷰, RESOLVED는 대상 상태와 상관없이 숨김 포트를 부르므로 호출 여부가 아니라 결과로 확인)
- RESOLVED는 공개 상태의 글을 숨기고, 이미 숨기거나 삭제한 글은 신고만 처리한다. DISMISSED는 글 상태를 유지한다. 처리 메모는 필수이며 같은 글의 다른 신고는 PENDING으로 남는다. (고침 #92: 한 건씩 처리하는 담당 계약 반영)

#92-S4 실패: 관리자 권한 [테스트]
- Given 비로그인 요청과 USER 회원 B의 요청이 있다
- When 각각 목록·상세·처리를 요청한다
- Then 비로그인은 401, 일반 회원은 403이며 신고/원문·처리 정보는 노출되지 않는다
- Then 저장 상태·이력·대상 글은 바뀌지 않는다. 신고자 또는 글 작성자인 ADMIN도 본인 처리 요청은 403이며, 관계없는 ADMIN의 요청은 정상 시나리오에서 확인한다. (고침 #92: 본인 처리 금지 반영)
- 역할 부여 후 재로그인으로 새 ADMIN 토큰이 적용되고, 회수 전 기존 토큰은 최대1시간 유지될 수 있는 Q2 정책을 따른다. 보안 선행 검증은 member가 담당하고 새 관리자 API의 비로그인/USER/ADMIN 실제 요청은 이 시나리오에서 확인한다 (고침 #92: member 담당 Q2 답변 반영)

#92-S5 실패: 미존재와 잘못된 입력 [테스트]
- Given 관리자 A가 없는 신고999 또는 필터·페이지·처리 결정·기대 버전·메모 규칙에 어긋나는 입력을 보낸다
- Then 없는 신고는 404·NOT_FOUND, 잘못된 입력은 400·VALIDATION과 확정된 안내 문구를 받는다. 처리·기각 모두 공백만 있는 메모와 정리 뒤 501자 메모를 거절하고, 1자와 500자는 허용하는지 검사한다. (고침 #92: 처리 메모 계약 반영)
- 신고 목록에서 받는 키의 깨진 UTF-8·빈 값·인코딩된 중복 키와 부호가 붙은 커서는 필드에 맞는 기존 400·VALIDATION 안내로 응답한다. (고침 #141: 신고 목록 쿼리 공통 파서 적용)
- Then 신고·대상 글·이력은 원본을 유지한다
- 삭제된 글의 존재와 신고 미존재를 혼동하지 않는다. Q4에서 허용한 상세 조회를 원본 삭제만으로 잘못 차단하지 않는다

#92-S6 실패: 충돌 [테스트]
- Given A와 C가 신고101의 version0을 읽고 서로 다른 최종 결정을 보낸다
- When A의 결정이 먼저 커밋되고 C가 version0으로 처리한다
- Then C는 409·CONFLICT이며 A의 결정·처리자·시각과 대상 조치가 유지된다
- 별도 PostgreSQL 연결/트랜잭션과 latch/barrier로 같은 버전을 읽은 실제 경합을 확인하고, 커밋 종료 후 새 트랜잭션에서 결정·이력·대상 상태를 확인한다. 기대 버전 사전 비교만으로 완료 처리하지 않는다 (고침 #92: #89의 실제 경합·최종 DB 상태 검증 기준 반영)
- 기각 뒤 같은 버전 재신고 경합([#112 범위 밖](../report/post-report.md#범위-밖)): 회원 A의 접수 요청이 별도 PostgreSQL 트랜잭션에서 "마지막 신고는 이전 버전 기각"을 읽고 대기하는 사이, A의 같은 대상 현재 버전 신고가 접수되고 관리자가 기각해 커밋한다. 대기하던 요청이 이어지면 409 `CONFLICT`이고, 커밋 뒤 새 트랜잭션에서 A의 같은 대상·같은 버전 신고는 한 건이다. 막는 방법은 기각 단계에서 고른다. (고침 #112: PR #276 리뷰) 같은 회원·같은 대상·같은 스냅샷 버전의 고유 인덱스로 막고, 접수 저장이 그 위반을 409로 바꾼다. (고침 #92: 막는 방법 확정, PR #863 리뷰에서 신고 접수 담당 동의)

#92-S7 경계: 처리 완료 신고의 재요청 [테스트]
- Given A가 신고101의 version0을 RESOLVED·메모 `확인 완료`로 처리해 커밋했으나 응답을 받지 못했다
- When A가 같은 신고·결정·기대버전·메모로 재전송한다
- Then 409 CONFLICT를 받고, 최신 상세에서 실제 최종 상태·처리자를 확인한다.
- When C가 같은 결정을 보내거나 A가 다른 메모/반대 결정으로 처리 완료 신고를 요청한다
- Then 같은 409가 반환되며 원래 처리자·시각·메모·버전·글 상태·이력은 유지된다.
- 재요청의 동일성을 구분하지 않고 모두 409를 반환한다. (고침 #92: 처리 완료 건 재조회 계약 확정)

#92-S8 실패: 게시글 조치와 처리 상태의 원자성 [테스트]
- Given 신고101은 미처리이고 대상 글은 공개 상태다.
- When 신고 처리와 대상 글 조치 사이에 DB 실패 또는 경쟁 상태 변경이 발생한다
- Then 합의된 트랜잭션/조건부 쓰기 계약에 따라 전체가 롤백되고 부분 처리·조용한 원문 삭제가 남지 않는다
- 신고 처리와 필요한 숨김은 하나의 원자적 작업이다. 신고 상태만 바꾸는 중간 단계는 따로 배포하지 않는다. (고침 #92: 담당자 답변으로 원자성 확정)
- 신고 누적만으로 글이 숨겨지지 않고, 관리자가 RESOLVED로 처리할 때만 적용되는지 확인한다.
- [리뷰 요청](https://github.com/likelion-backendschool-9th/pawmento/pull/106#issuecomment-6998962206)을 반영해 **관리자 숨김과 작성자 수정이 같은 게시글 버전 검사에 참여**하도록 Q3·Q5·Q6의 포트/저장/검사 계약에 명시한다. 신고 version 검사만으로 게시글 경합을 보호했다고 간주하지 않는다. 실제 community 저장 구현과 변경 파일은 담당자와 합의한다
- 이 경합은 community 숨김 입력 포트가 머지된 뒤 처리 PR에서 실제 community 저장과 함께 확인한다. 숨김 포트 단독의 버전 검사는 community 이슈에서 확인한다. (고침 #92: 검사 위치)
- 경합 사례: 작성자 수정 트랜잭션이 VISIBLE 게시글의 본문·버전을 읽은 상태에서 대기한다. 별도 관리자 트랜잭션이 숨김과 신고 처리를 먼저 커밋한 뒤, 대기 중이던 작성자가 이전 버전으로 수정을 저장한다. 실제 PostgreSQL의 별도 연결/트랜잭션과 latch/barrier로 이 순서를 제어한다
- 기대 결과: 늦은 작성자 수정 요청은409로 거절된다. 두 트랜잭션 종료 뒤 새 트랜잭션에서 관리자 숨김 상태와 숨김 커밋 시점의 기존 본문, 성공한 신고 처리 결과가 보존되고 작성자의 오래된 본문이 저장되지 않았음을 확인한다. 작성자 수정 실패로 이미 커밋된 관리자 처리를 롤백하거나 되돌리지 않는다 (고침 #92: 관리자 숨김 선커밋 뒤 오래된 작성자 수정의409·최종 상태 보존 검증 추가)
- admin에서 community의 작성자 삭제 유스케이스를 관리자 권한 우회용으로 호출하거나 다른 도메인 JPA를 직접 수정하지 않는다

#92-S9 경계: 기존 글 동작과 구조 [테스트]
- Given 관리자 운영 경로가 추가됐다
- When 기존 작성자 글 수정·삭제, 일반 공개 조회, 권한 거절과 새 운영 요청을 실행한다
- Then 기존 community 200/204·403·404·409 및 soft delete 계약을 유지하고 새로운 운영 권한이 일반 경로로 확장되지 않는다
- 숨긴 글은 공개 목록에서 제외한다. 작성자 상세만 200과 제목·숨김 안내를 반환하고 비작성자·비로그인은 404를 받는다. 작성자 수정은 409, 소프트 삭제는 허용한다. 삭제 뒤에는 작성자 상세도 404이며 신고 기록은 유지된다. (고침 #92: 작성자 전용 숨김 안내 반영) 이 글 쪽 동작은 community 이슈(#864)에서 검사하고, 처리 PR은 처리 뒤 공개 상세가 404인지만 통합으로 확인한다. (고침 #92: 검사 위치)
- Then domain은 순수 자바 객체/`domain/exception`이며 JPA 엔티티는 `adapter/out/persistence`에 둔다
- Then 다른 도메인 연결은 합의된 입력 포트를 사용하고 domain에 Spring·JPA·application·adapter 의존을 추가하지 않는다
- 공용 아키텍처 검사와 기존 community/member 테스트 수정은 Q6에서 합의한 파일에 한정한다

#92-S10 실패: 상세를 본 뒤 고쳐진 글 [테스트]
- Given 신고 101은 PENDING·version 0이고, 대상 글 7은 공개·version 3이다. 관리자 A가 상세에서 `targetVersion: 3`을 봤다
- When 작성자가 글 7을 고쳐 version 4가 된 뒤, A가 `{"resolution":"RESOLVED","version":0,"targetVersion":3,...}`로 처리한다
- Then 409 `CONFLICT`이고, 신고는 PENDING·version 0에 처리 컬럼이 비어 있으며, 글 7은 공개·version 4다
- When A가 상세를 다시 읽고 `targetVersion: 4`로 처리한다
- Then 200이고 신고는 RESOLVED, 글 7은 숨겨진다
- DISMISSED는 `targetVersion`이 달라도 200이다. 글을 바꾸지 않기 때문이다. (고침 #92: PR #863 리뷰로 새로 생긴 동작)

#92-S11 실패: 회원 하드 삭제와 겹친 처리 [테스트]
- Given 신고 101은 PENDING이고, 대상 글 7의 작성자가 하드 삭제 중이다. 하드 삭제 트랜잭션이 글 7을 잠가 지웠고 아직 신고 보관본을 비우지 않았다
- When 관리자 A가 신고 101을 RESOLVED로 처리한다
- Then A의 처리는 글 숨김에서 하드 삭제를 기다리고, 기다리는 동안 신고 101을 잠그지 않는다. 하드 삭제는 교착 없이 보관본을 비우고 커밋한다. 그 뒤 A의 숨김은 글이 지워져 409이고, 신고 101은 PENDING에 보관본이 비어 있다
- Given 처리 API가 생기기 전 DB에서 DISMISSED로 바꿔 처리 필드가 빈 신고가 있다
- Then 그 글 작성자의 하드 삭제가 이 신고의 보관본을 비워도 제약에 걸리지 않는다. 배포 전 운영 DB에 처리 필드가 빈 RESOLVED·DISMISSED 행이 있는지 `SELECT count(*) FROM reports WHERE status <> 'PENDING' AND processed_at IS NULL;`로 확인하고, 있으면 그 행은 1년 정리(#649)에서 접수 시각을 기준으로 지운다(#649-S1) (고침 #92: #970 리뷰로 새로 생긴 동작)

#649-S1 정상·경계: 처리 1년 뒤 보관본 정리 [테스트]
- Given 처리한 지 1년 1일 된 RESOLVED 신고(보관본 이미지 1장), 기각한 지 364일 된 신고(이미지 1장), 2년 전 접수한 PENDING 신고, 2년 전 기각했고 하드 삭제로 보관본만 비운 신고, 처리 필드 없이 2년 전 DB에서 기각한 예전 신고가 있다. 모두 상세 사유가 있다
- When 매일 도는 정리 작업이 돈다
- Then 1년 지난 신고와 예전 신고는 보관본 제목·본문·상세 사유가 비고 `snapshot_cleared_at`이 적히며 `version`이 1 오른다. 신고 행과 상태·처리자·처리 시각·처리 메모·대상 작성자는 남는다. 이미지 참조가 지워져 media 정리가 다른 신고가 가리키지 않는 파일을 회수한다
- Then 하드 삭제로 보관본만 비운 신고는 상세 사유만 지우고 비운 시각은 그대로다. 364일 된 신고와 PENDING 신고는 보관본·상세 사유·이미지가 그대로다
- When 정리 작업이 다시 돈다
- Then 이미 지운 신고는 다시 갱신하지 않는다

## 범위 밖

- 신고 접수 구현은 Q1에서 담당·이슈를 따로 정한다. 사용자 접수 API를 관리자 계획에서 임의 구현하지 않는다
- member의 관리자 계정·역할 부여/회수 구현, 마이페이지, 질문 풀 관리, 공지·회원 제재·카테고리 운영
- 엽서 판매 운영은 우체통/판매 계약을 별도 확인한 다음 계획으로 분리한다. 이번 신고 기능에 함께 넣지 않는다
- 프론트 구현·HTTP 연결·화면 변경·공통 디자인 토큰 수정. 후속 프론트 작업은 기존 토큰을 그대로 사용하며 변경이 필요하면 사용자에게 먼저 알린다
- 삭제 원문 무기한 보관·전체 개인정보 열람·공통 감사 시스템·신규 전역 예외/핸들러를 합의 없이 도입하는 작업
- 이번 문서 PR을 구현 완료로 표시하거나 기능 이슈를 닫는 작업
- 관리자 상세에서 스냅샷 이미지 보기. 관리자용 이미지 경로에 media 접근 규칙이 필요해 별도 이슈([#865](https://github.com/likelion-backendschool-9th/pawmento/issues/865))로 한다. 이미지 참조는 지금처럼 보관한다. (고침 #92: [스냅샷 이미지 계획](../report/snapshot-media.md#범위-밖)이 #92로 넘긴 항목을 분리)
- community 글 숨김 입력 포트와 숨긴 글의 공개·작성자 동작. community 담당의 #864에서 한다

## 관리자 신고 화면 연동

- 목록은 [#666 신고 목록 화면 계획](report-list.md)의 상태 필터·커서·빈 응답·만료 표시를 따른다. (고침 #666: 닫은 계획 PR #480 대신 새 계획 문서로 연결)
- 상세 화면은 [신고 상세 화면 계획](report-detail.md)을 따른다.
- [#745 상세](https://github.com/likelion-backendschool-9th/pawmento/issues/745)와 [#746 처리·기각](https://github.com/likelion-backendschool-9th/pawmento/issues/746)은 이 문서의 #92 상세·처리 API 계약 옆에 화면과 데모 표본을 함께 구체화한다. 상세와 처리 동작은 각 API가 연결될 때 노출한다. 대시보드에서 쓰는 상태별 전체 건수는 [대시보드](dashboard.md#645-r3-운영-현황-데이터)의 #747을 따른다.

### #645-S1 실제 신고 목록에서 신고 확인 [직접]

- Given 승인된 검증 환경에 대기 상태 신고 3건이 있고 그중 1건의 스냅샷이 만료됐다. 한 페이지 크기는 2건이고 기각 상태 신고는 0건이다.
- When 관리자가 대기 목록을 열어 다음 커서로 이동하고, 기각 필터와 일시 조회 실패 뒤 재시도를 확인한다.
- Then 대기 신고 2건과 다음 커서가 보이며 다음 페이지에는 남은 1건이 보인다. 만료 건은 만료 표시를 유지하고, 기각 필터의 빈 결과와 조회 실패를 각각 안내한다. 목록 계약과 권한은 #92-S1·S4·S5를 재사용한다.

## 작업 순서

목록(#313)과 상태 집계(#747)는 연결했다. 남은 일은 아래 순서이고, 1과 2는 구현 PR을 하나씩 올린다. (고침 #92: 상세·처리 착수 계획)

1. 상세 조회 — #92-S2, #92-S4·S5의 상세 범위
   - 선행: community 입력 포트 ①
   - 파일: `report/application/port/in/GetReportDetailUseCase.java`·`ReportDetailResult.java`, `report/application/port/out/FindReportDetailPort.java`·`FindTargetStatesPort.java`(버전), `report/application/service/GetReportDetailService.java`, `ReportPersistenceAdapter.java`·`ReportJpaRepository.java`(상세 읽기), `PostReportTargetAdapter.java`(버전 전달), `AdminReportController.java`·`ReportDetailResponse.java`
   - 확인: `./gradlew test --tests 'com.pawmento.report.*'`
2. 처리·기각 — #92-S3, S4~S11의 처리 범위
   - 선행: 1, community 입력 포트 ②(#864)
   - 파일: `ReportJpaEntity.java`·`db/report-schema.sql`(세 컬럼과 CHECK, 재신고 고유 인덱스), report 도메인의 처리 규칙, `DecideReportUseCase.java`·`DecideReportCommand.java`·`DecideReportService.java`, 조건부 갱신 출력 포트와 `ReportPersistenceAdapter.java`, `HideReportTargetPort.java`·`PostHideAdapter.java`(숨김 호출, 고침 #92: 처리 구현), `AdminReportController.java`·`DecideReportRequest.java`
   - 확인: 같은 명령. S6·S8은 실제 PostgreSQL의 별도 트랜잭션과 latch로 확인한다
   - #748 관련 신고 조회가 먼저 머지됐으면 그 조회의 `processedAt`을 `processed_at`에 잇고 #748-S5를 함께 확인한다. ([#748 작업 순서](member-pets-reports.md#작업-순서), 고침 #748: PR #948 리뷰)
3. 1년 보관본 정리 — #649에서 `processed_at` 기준으로 한다. 정리 유스케이스(`PurgeExpiredReportSnapshotsUseCase`)는 report에 두고, 새 스케줄러를 만들지 않고 기존 `LocationUsageCleanupScheduler`(매일 04:10 KST, 기본 켜짐)에서 함께 부른다. #649-S1

## 정한 것

- 이번 요청은 문서와 PR을 통한 팀 합의이며 코드 구현 허가가 아니다
- 백엔드부터 작은 작업 단위로 진행하고 프론트는 별도 작업·PR로 분리한다
- 타 담당 영역은 테스트·설정·리팩터링까지 사전 합의 없이 변경하지 않는다
- 예외는 기존 공통 기본 예외를 사용한다. 도메인 예외 재포장·도메인별 Advice·전역 핸들러에 개별 도메인 등록을 추가하지 않는다
- report 쪽 상세·처리는 관리자 담당이 구현하고, community 글 숨김은 community 담당이 별도 이슈로 만든다. 상세 조회 PR과 처리·기각 PR을 나눠 올린다. (2026-12-07 관리자 담당 결정)
- community는 `ListPostStatesUseCase`의 결과에 현재 글 버전을 더한다(입력 포트 ①). (2026-12-07 community 담당 동의, PR #863 리뷰)
- 숨김 입력 포트 ②는 [community에 요청하는 입력 포트](#community에-요청하는-입력-포트)대로 한다. 관리자가 본 글 버전을 확인하고, 숨긴 글의 댓글·첨부·작성자별 목록을 막는다. 작성자에게 댓글을 보이지 않고 댓글 수정을 404로 하는 것은, 작성자 상세가 제목과 안내만 보여 주고 댓글 작성자에게는 숨긴 글이 보이지 않기 때문이다. (2026-12-07 community 담당 동의, PR #863 리뷰 Q7)
- 기각 뒤 같은 버전 재신고 경합은 `(target_type, target_id, reporter_id, snapshot_target_version)` 고유 인덱스로 막는다. 재신고 규칙상 같은 회원·대상·스냅샷 버전은 두 건 생기지 않고, `snapshot_target_version`이 not null이라 null로 인덱스를 빠져나가지 않는다. 인덱스 이름은 `PENDING_UNIQUE_INDEX`처럼 `ReportJpaEntity` 상수로 두고 `report-schema.sql` 주석과 맞춘다. 409 변환은 `ReportPersistenceAdapter.save`에 조건 하나를 더한다. (2026-12-07 신고 접수 담당 동의, PR #863 리뷰 Q8)
- 처리 시각 컬럼은 `processed_at`(timestamptz, UTC)이다. 처리·기각할 때 한 번 쓰고 바꾸지 않으며, 1년 보관본 정리(#649)가 이 값을 기준으로 쓴다. (2026-12-07 #649 보관본 정리 담당 확인)
- 1년 보관본 정리(#649)는 report의 정리 유스케이스를 기존 member `LocationUsageCleanupScheduler`에 연결해 돌린다. 새 스케줄러를 만들지 않는다. 보유기간이 지난 것을 매일 지우는 같은 성격의 작업이고, 기본으로 켜져 있어 따로 켤 일이 없다. 두 정리는 서로 실패해도 따로 돌고, 이 스케줄러를 끄면(`PAWMENTO_LOCATION_USAGE_CLEANUP_ENABLED=false`) 보관본 정리도 멈춘다. 스케줄러 파일은 member 담당 리뷰를 받는다. (2026-12-08 신고 담당과 결정)
- 1년은 처리 시각에서 한국 날짜 기준 1년이다(`Asia/Seoul`의 `minusYears(1)`). 처리 필드가 빈 예전 RESOLVED·DISMISSED 행은 처리 시각을 모르므로 접수 시각으로 본다. 접수는 처리보다 늦을 수 없어 1년보다 일찍 지울 수는 있어도 늦게 지우지는 않는다. (#649)
- 정리는 보관본 제목·본문, 상세 사유(`reason_detail`), 보관본 이미지 참조를 지우고 `snapshot_cleared_at`을 적는다. 하드 삭제로 보관본만 먼저 비운 신고(비운 시각 있음, 상세 사유 남음)도 1년이 지나면 상세 사유를 지운다. 이때 비운 시각은 처음 값을 둔다. 관리자가 먼저 읽어 둔 신고가 옛 내용으로 저장되지 않게 `version`을 올린다. (#649)
- 처리 정보 CHECK 때문에, 다른 담당 테스트가 RESOLVED·DISMISSED 신고 행을 직접 넣거나 바꿀 때는 `processed_by`, `processed_at`, `resolution_note`를 함께 채운다. 처리 PR은 검증 내용은 두고 이 데이터만 고쳤다. (2026-12-08 회원 담당 확인, `HardDeleteWithdrawnMembersTest`, PR #970)

## 가정

- 개발 서버의 `reports`에는 RESOLVED·DISMISSED 행이 없다. 처리 API가 없었기 때문이다. 처리 PR을 배포하기 전에 `select status, count(*) from reports group by status`로 확인하고, 있으면 CHECK 제약을 넣기 전에 알린다.
- 관리자 권한은 경로 보호(`/api/v1/admin/**`)에 더해 서비스에서 DB 역할을 다시 본다. 집계 API(#747)와 같다.
- 재신고 고유 인덱스를 만들 때 이미 같은 회원·대상·스냅샷 버전의 신고가 두 건 이상 있으면 인덱스 생성이 실패한다. 접수 규칙상 생기지 않지만, 배포 전에 같은 묶음으로 세어 확인한다.
- 재신고 고유 인덱스는 대상 버전이 오르지 않는 복구가 없다는 전제에 기댄다. [게시글 신고 계획](../report/post-report.md#범위-밖)이 이 인덱스를 미룬 이유가 그 복구다. 지금은 숨김 해제가 범위 밖이라 문제가 없다. 나중에 숨김 해제처럼 글을 되살리는 기능을 만들면 그때 글 버전을 올려야 같은 회원이 다시 신고할 수 있다. (고침 #92: PR #863 리뷰)

## 참고

- [관리자 담당 경계](README.md), [report](../report/README.md), [게시글 신고 계획](../report/post-report.md), [community](../community/README.md), [글 CRUD](../community/post.md)
- [인증](../member/auth-base.md), [백엔드 구조](../backend-architecture.md), [공통 예외](../backend-exceptions.md), [검사 기준](../testing.md)
- [브라우저 데모 모델](../../frontend/features/community/types/community.ts), [신고 데모 흐름](../../frontend/mocks/handlers/lifeUseCases.ts): 서버 계약 채택의 근거가 아니라 기존 UI 동작 비교 자료
