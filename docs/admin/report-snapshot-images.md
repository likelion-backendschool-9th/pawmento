# 관리자 신고 상세에서 신고 당시 글 이미지 보기

[이슈 #865](https://github.com/likelion-backendschool-9th/pawmento/issues/865) · [신고 스냅샷 이미지 #498](../report/snapshot-media.md) · [신고 상세 API #92-R2](report-management.md#상세-응답) · [신고 상세 화면 #745](report-detail.md)

## 한눈에

- 끝나면: 관리자가 신고 상세를 열면 접수 당시 글 아래에 그때 붙어 있던 이미지가 순서대로 썸네일로 보이고, 누르면 원본이 열린다. 작성자가 글을 지웠거나 이미지를 뺐거나, 관리자가 처리해 글을 숨긴 뒤에도 보인다. 관리자가 아니거나 그 신고가 가리키지 않는 이미지, 보관본이 정리된 신고의 이미지는 이 경로로 열리지 않는다.
- 결정 필요: 없음. media 입력 포트와 스냅샷 이미지 조회는 각 담당이 확인했다([정한 것](#정한-것)).
- 규모: 4단계, PR 1개. 화면 단계는 #746 처리 화면이 머지된 뒤 한다. 같은 상세 컴포넌트를 고치기 때문이다.

## 요구사항

### #865-R1 상세에 신고 당시 이미지 목록 싣기

- `GET /api/v1/admin/reports/{reportId}`의 `snapshot`에 `images`를 더한다. 신고 당시 순서(`sort_order`)대로 `{"assetId", "contentUrl", "thumbnailUrl"}`이고, 이미지가 없는 신고는 빈 배열이다.
  - 주소는 `/api/v1/admin/reports/{reportId}/images/{assetId}/content`와 `/thumbnail`이다. 커뮤니티 글 첨부 응답(`PostResponse.Attachment`)과 같은 모양이다.
- 보관본이 정리된 신고(`snapshotExpired: true`)는 지금처럼 `snapshot`이 null이라 이미지도 없다. 정리 작업(탈퇴 30일 뒤 `clearOfAuthor`, 처리 1년 뒤 #649)이 스냅샷 이미지 행을 함께 지우기 때문이다.
- 목록 API와 그 응답은 바꾸지 않는다.

### #865-R2 관리자 이미지 경로

- `GET`·`HEAD /api/v1/admin/reports/{reportId}/images/{assetId}/content`와 `/thumbnail`을 더한다. report의 관리자 웹 어댑터에 둔다.
- 순서: 상세와 같은 `CheckReportAdminAccessPort`로 지금 DB 역할이 ADMIN인지 본다(아니면 403) → 신고가 있고 보관본이 정리되지 않았으며 그 스냅샷 이미지에 `assetId`가 있는지 본다(아니면 404) → [media 입력 포트](#정한-것)로 파일을 읽는다.
- 응답 헤더는 커뮤니티 첨부 경로와 같다: 저장된 MIME, `nosniff`, `Cache-Control: private, no-store`, `inline` 파일 이름. 썸네일이 없는 이미지의 `/thumbnail`은 404다.
- 경로의 `reportId`·`assetId`는 양의 Long이다. 아니면 400 `VALIDATION`이다. 상세와 같은 `reportId` 문구를 쓴다.
- 이 경로로 신고와 상관없는 이미지나 다른 신고의 이미지는 열리지 않는다. 숨김·삭제된 글의 일반 첨부 경로는 지금처럼 404다(#92 Q3).

### #865-R3 상세 화면에 이미지 보이기

- 접수 당시 글 아래에 썸네일을 신고 당시 순서대로 보인다. 썸네일을 누르면 원본이 새 탭에서 열린다. 대체 텍스트는 ‘신고 당시 이미지 n’이다.
- 이미지를 불러오지 못하면(404·409·네트워크) 그 자리에 ‘이미지를 볼 수 없어요’를 보이고 나머지 이미지는 그대로 보인다.
- 이미지가 없으면 이미지 영역을 보이지 않는다. 보관본이 정리된 신고는 지금처럼 보관 기간 안내만 보인다.
- 응답 검사: `images`가 배열이 아니거나, 항목의 `assetId`가 양의 정수가 아니거나, 주소가 그 신고·자산의 관리자 경로가 아니면 상세 전체를 일시 오류로 안내한다([#745-R3](report-detail.md#745-r3-오류권한늦은-응답)과 같다). 화면은 서버가 준 주소만 쓴다.
- 데모는 예시 신고 한 건에 정적 예시 이미지 두 장을 둔다. 업무 API는 부르지 않는다.

## 시나리오

### #865-S1 상세에 신고 당시 이미지 순서대로 [테스트]

- Given 회원 B의 글 7에 이미지 11, 12가 이 순서로 붙어 있고, A가 글 7을 신고해 신고 101이 됐다. 글 8에는 이미지가 없고 신고 102가 됐다.
- When 관리자가 101과 102의 상세를 조회한다.
- Then 101의 `snapshot.images`는 11, 12 순서이고 각 주소는 `/api/v1/admin/reports/101/images/11/content`처럼 101의 경로다. 102는 빈 배열이다.

### #865-S2 지우거나 빼거나 숨긴 뒤에도 보기 [테스트·직접]

- Given S1의 신고 101이 있다.
- When 작성자 B가 글 7에서 이미지 11을 빼고 media 작업 처리가 돈다. 이어서 관리자가 101을 `RESOLVED`로 처리해 글 7이 숨겨진다. 다른 경우로 B가 글 7을 지운다.
- Given 이미지를 빼거나 글을 숨기·지우기 전에, 일반 첨부 경로로 11·12의 `/posts/7/attachments/{id}/content`와 `/thumbnail` 응답 바이트를 각각 받아 둔다.
- Then 관리자 경로 `/admin/reports/101/images/{id}/content`는 200이고 받아 둔 같은 이미지의 `/content` 바이트와 같다. `/thumbnail`은 200·`image/jpeg`이고 받아 둔 같은 이미지의 `/thumbnail` 바이트와 같다. 같은 이미지의 원본과 썸네일 바이트는 서로 다르고, 11과 12의 바이트도 서로 다르다. 두 경로가 같은 파일이나 다른 이미지의 파일을 내보내는 경우를 잡기 위해서다. (고침 #865: PR #1001 리뷰, 썸네일은 업로드 파일이 아니라 따로 만든 JPEG라 업로드 파일과 비교하지 않는다)
- Then 같은 때 일반 첨부 경로(`/posts/7/attachments/11/content`)는 404다.
- Then 화면에서 101의 상세를 열면 썸네일 두 장이 순서대로 보이고 누르면 원본이 열린다.

### #865-S3 권한과 관계 없는 이미지 [테스트]

- Given S1의 신고 101(이미지 11, 12)과 신고 102(이미지 없음), 신고되지 않은 글의 이미지 21이 있다.
- When 비로그인, 일반 회원, 역할을 회수한 관리자, 관리자가 각각 `/admin/reports/101/images/11/content`를 요청한다. 관리자가 `/admin/reports/102/images/11/content`, `/admin/reports/101/images/21/content`, 없는 신고 `/admin/reports/999/images/11/content`를 요청한다.
- Then 비로그인 401, 일반 회원·회수한 관리자 403, 관리자 200이다. 102의 11, 101의 21, 없는 신고는 모두 404이고 파일을 읽지 않는다.
- When report의 검사를 거치지 않고 media 입력 포트를 직접 부른다. 일반 회원 id로 (101, 11)을, 관리자 id로 (102, 11)과 (101, 21)을, 보관본이 정리된 신고로 (101, 11)을 요청한다.
- Then 모두 media의 없음(404)과 같이 거절되고 파일을 열지 않는다. 관리자 id로 (101, 11)을 요청하면 읽는다. (고침 #865: PR #1001 리뷰, 포트가 스스로 읽기 권한을 확인)

### #865-S4 보관본이 정리된 신고 [테스트]

- Given 신고 101의 이미지 주소를 관리자가 받아 두었다.
- When 작성자가 탈퇴하고 30일 보관이 끝나 보관본이 정리된다. 다른 경우로 처리 1년이 지나 정리된다(#649).
- Then 상세의 `snapshotExpired`는 true이고 `snapshot`은 null이다. 받아 둔 주소는 404이고, 정리 작업 전후의 media 보존 해제·파일 정리 동작은 바뀌지 않는다.

### #865-S5 작성자에게는 같게 보인다 [테스트: snapshot-media #498-S5]

- 업로더·가족이 쓰는 media 경로는 바꾸지 않으므로 #498-S5가 그대로 통과하는지 확인한다. 새 포트는 이 경로에서 쓰지 않는다.

### #865-S6 화면의 오류와 검사 [테스트]

- Given 상세 응답의 이미지가 세 장이고 둘째 이미지의 썸네일이 404다. 다른 경우로 응답의 `images`가 배열이 아니거나, 주소가 다른 신고(`/admin/reports/102/…`)를 가리킨다.
- Then 첫째·셋째는 보이고 둘째 자리에 ‘이미지를 볼 수 없어요’가 보인다. 모양이 다른 응답과 다른 신고의 주소는 상세 전체가 일시 오류다.
- 데모 상세에서 예시 이미지 두 장이 보이고 업무 API 요청은 0건이다.

## 범위 밖

- 이미지 다운로드, 원본을 신고 전용 폴더로 복사하기. [스냅샷 이미지 정한 것](../report/snapshot-media.md#정한-것)대로 파일은 복사하지 않는다.
- 댓글 신고의 이미지(#603). 댓글에는 사진이 없다.
- 신고 목록의 이미지 표시. 목록은 지금 필드만 둔다.
- 스냅샷 이미지 저장·보존·정리 규칙(#498, #649). 바꾸지 않는다.
- 회원 조회 화면에서 신고 이미지 보기.

## 작업 순서

1. media 입력 포트와 서비스, 읽기 권한 확인 — S3의 media 부분, S5
   - 파일: `media/application/port/in` 새 입력 포트, `media/application/port/out` 새 출력 포트 `CheckReportEvidenceAccessPort`, `media/adapter/out/access` 새 어댑터, `media/application/service` 새 서비스와 테스트. 기존 media 파일은 바꾸지 않는다
   - report의 새 입력 포트 `CanReadReportEvidenceUseCase`와 서비스도 이 단계에서 더한다. 새 media 어댑터가 부르기 때문이다
   - 확인: media 서비스 단위 테스트, `MediaUploadScenarioTest`의 #498-S5
2. report 상세에 이미지 목록, 관리자 이미지 경로 — S1, S2, S3, S4
   - 파일: `LoadReportSnapshotAttachmentPort`와 `ReportPersistenceAdapter`, `ReportDetailResult`·`ReportDetailResponse`, 상세 서비스, 새 이미지 조회 서비스와 media 어댑터, `AdminReportController` 또는 새 관리자 이미지 컨트롤러
   - 확인: `ReportScenarioTest` 또는 관리자 신고 시나리오 테스트의 #865-S1~S4 (Linux 컨테이너)
3. 화면 — S2의 화면 부분, S6 (#746 머지 뒤)
   - 파일: admin `adminReportApi.ts`(응답 검사), `types/adminReport.ts`, `AdminReportDetail.tsx`, `adminPreviewData.ts`, 예시 이미지
   - 확인: `npm test`, `npx tsc --noEmit`, 바꾼 파일 `npx eslint`
4. 개발 서버에서 S2를 직접 확인한다.

## 정한 것

- media 입력 포트 `GetReportEvidenceMediaUseCase`(가칭)를 더한다. 입력은 `memberId`(요청한 회원), `reportId`, `assetId`, `thumbnail`이고 결과는 기존 `GetMediaPreviewResult`다. (media 담당 확인, PR #1001) (고침 #865: PR #1001 리뷰, 포트가 읽기 권한을 스스로 확인하도록 회원·신고 id를 받는다)
  - 목적이 `COMMUNITY_POST_ATTACHMENT`이고 상태가 `READY`, `DELETING`, `files_retained_at`이 있는 `DELETED` 중 하나이며 검증된 원본(`verified`)이 있을 때만 읽는다. 그 밖은 기존 예외(없음 404, 상태 409)와 같게 거절한다.
  - `DELETING`도 읽는다. 작성자가 이미지를 뺀 직후 작업 처리가 돌기 전에도 파일은 있고, 스냅샷이 가리키면 작업 처리가 파일을 보존하기 때문이다(#498-R2).
  - 포트가 읽기 권한을 스스로 확인한다. 파일을 열기 전에 새 출력 포트 `CheckReportEvidenceAccessPort.canRead(memberId, reportId, assetId)`를 부르고, 거짓이면 없음(404)과 같이 거절한다. 이 출력 포트는 새 media 어댑터가 report의 새 입력 포트 `CanReadReportEvidenceUseCase`를 불러 구현한다. 기존 `MediaReferenceAdapter`가 report의 `HasReportSnapshotAttachmentUseCase`를 부르는 것과 같은 방향이다. (고침 #865: PR #1001 리뷰)
  - 포트는 확인을 통과한 그 자리에서 파일을 열어 결과에 담는다. 열기를 응답을 쓸 때(`getInputStream`)로 미루면 그사이 권한 회수나 보관본 정리를 다시 보지 않고 파일을 읽게 되기 때문이다. 응답이 스트림을 다시 달라고 하면(Range 요청 등) 같은 확인을 다시 한 뒤에 연다. HEAD는 열어 둔 스트림을 닫고 본문 없이 답한다. 관리자 역할은 회원 엔티티가 아니라 member의 값 조회(`GetCurrentMemberRoleUseCase`)로 읽는다. 엔티티로 읽으면 같은 요청에서 먼저 읽어 둔 회원(요청 영속성 컨텍스트)을 다시 써서, report 확인과 media 확인 사이에 회수된 역할을 놓친다. 신고·이미지 관계도 값 조회다. (고침 #865: PR #1021 리뷰)
  - `CanReadReportEvidenceUseCase`는 한 트랜잭션에서 요청한 회원이 지금 DB 역할로 ADMIN인지(`CheckReportAdminAccessPort`), 신고가 있고 보관본이 정리되지 않았는지, 그 신고의 스냅샷 이미지에 `assetId`가 있는지를 모두 볼 때만 참이다. 예외를 던지지 않고 참·거짓만 돌려준다.
  - 그래서 다른 호출자가 report의 관리자 경로를 거치지 않고 이 포트를 불러도, 관리자 권한과 이 신고·이미지 관계가 없으면 보존 이미지를 읽을 수 없다. 호출자를 구조 검사로 제한하지는 않는다. 처음에는 report가 먼저 확인하고 media는 `InspectReportSnapshotPort.isInReportSnapshot(assetId)`로 어떤 신고든 가리키는지만 다시 보려 했는데, 그 검사로는 권한 없는 호출을 막지 못해 바꿨다.
  - report의 관리자 경로는 지금처럼 먼저 확인해 403(관리자 아님)과 404(관계 없음)를 가른다. media의 확인은 마지막 관문이라 두 번 확인한다. 두 확인 사이에 보관본이 정리되면 media가 404로 거절한다.
  - 업로더·가족이 쓰는 기존 경로(`GetAttachedMediaUseCase`, 미리보기, 상태 조회)는 바꾸지 않는다. 그래서 작성자에게 보이는 응답은 지금과 같다(#498-S5).
- media 쪽 새 포트·서비스·테스트는 이 기능 PR에서 관리자 담당이 만들고 media 담당의 리뷰를 받는다. 기존 media 파일은 바꾸지 않는다. (media 담당 확인, PR #1001)
- `LoadReportSnapshotAttachmentPort`에 신고 하나의 이미지 id 목록(순서대로)과 이 신고가 이 이미지를 가리키는지 두 조회를 더한다. `report_snapshot_attachment` 테이블·저장·정리 코드는 바꾸지 않는다. (신고 접수 담당 확인, PR #1001)
- 이미지 경로는 media가 아니라 report의 관리자 경로(`/admin/reports/{reportId}/images/{assetId}`)에 둔다. 신고와 이미지의 관계는 report만 알고, 관리자 경로 보호와 DB 역할 확인을 상세와 같이 쓰기 위해서다. 커뮤니티 첨부 경로가 글과 첨부 관계를 확인한 뒤 media 포트를 부르는 방식([media README](../media/README.md#다른-도메인이-쓰는-방법) 4)과 같다.
- 이미지 주소는 서버가 상세 응답에 싣고 화면은 그대로 쓴다. 커뮤니티 첨부와 같고, 경로를 바꿔도 화면을 고치지 않아도 된다.
- 이미지는 쿠키 인증이라 `<img src>`로 읽는다. 따로 fetch해 blob으로 바꾸지 않는다.

## 가정

- 이미지 메타데이터(크기·너비·높이)는 싣지 않는다. 썸네일은 화면에서 고정 크기 칸에 맞춘다.
- 신고 이미지 저장 설정(`pawmento.report.snapshot-images.enabled`)이 꺼진 동안 접수된 신고는 이미지 행이 없어 빈 목록이다.
- 썸네일이 없는 이미지는 화면에서 ‘이미지를 볼 수 없어요’로 보이고 원본 링크는 그대로 둔다.

## 참고

- 보존한 자산은 상태가 `DELETED`이고 `files_retained_at`으로만 표시된다. 기존 `GetAttachedMediaService`는 `requireAttached`에서 `READY`와 참조 수 1 이상을 요구하므로 이 자산을 읽을 수 없다. 관리자가 처리해 숨긴 글의 이미지는 `READY`이지만 일반 첨부 경로가 숨긴 글을 404로 막는다(#92 Q3).
- 스냅샷 이미지 테이블(`report_snapshot_attachment`)은 `media_assets`에 FK가 없고 `asset_id`에 인덱스가 있다(#498 1단계). 정리 작업은 이 행을 지우고, media 정리 작업이 더 가리키지 않는 자산의 보존 표시를 비운 뒤 고아 파일 정리가 24시간 지난 파일을 지운다.
- [신고 관리 계획](report-management.md) · [신고 상세 화면](report-detail.md)
