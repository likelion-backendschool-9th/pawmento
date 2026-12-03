# 신고 스냅샷에 글 이미지 남기기

관련 이슈: [#498](https://github.com/likelion-backendschool-9th/pawmento/issues/498)

## 한눈에
- 끝나면: 글을 신고하면 그때 붙어 있던 이미지 id가 순서대로 신고 스냅샷에 남는다. 작성자가 글을 지우거나 이미지를 빼도, 신고가 가리키는 이미지 파일은 내부에 보존한다. 작성자에게 보이는 응답은 신고가 없을 때와 같다.
- 결정 필요: 없음
- 규모: 3단계. 글에 이미지 붙이기(#361 6단계)는 #501로 이미 develop에 있으므로, 이 작업이 끝나기 전까지는 신고된 글을 지우면 이미지도 지워진다(#361-S14)

## 1. 접수 때 이미지 남기기 (#498-R1)
글을 신고하면 그 순간 글에 붙은 이미지 id를 순서대로 신고 스냅샷에 저장한다.

#498-S1 정상 [테스트]
- Given 회원 B가 쓴 글 7에 이미지 11, 12가 이 순서로 붙어 있다
- When  회원 A가 `POST /api/v1/reports`에 `{"targetType":"POST","targetId":7,"reasonType":"HARMFUL"}`을 보낸다
- Then  201이고 그 신고의 스냅샷 이미지로 (11, 순서 0), (12, 순서 1)이 저장된다
- When  B가 글 7의 이미지를 `[12]`로 바꾸고, media 작업 처리(`ProcessMediaWorkUseCase`)가 돈다
- Then  신고 스냅샷의 이미지 id는 11, 12 그대로다. 11은 지금처럼 `DELETING`을 거쳐 내부 상태 `RETAINED`가 되고 파일은 남는다

#498-S2 이미지 없는 글 [테스트]
- Given 이미지가 없는 글 8
- When  A가 글 8을 신고한다
- Then  201이고 그 신고의 스냅샷 이미지는 없다

## 2. 신고가 가리키는 파일을 보존하기 (#498-R2)
작성자가 이미지를 빼거나 글을 지우면 지금처럼 삭제가 예약된다. 파일을 지우는 삭제 작업이 신고 스냅샷을 확인해, 신고가 가리키는 파일은 지우지 않고 보존한다. 작성자에게는 보존 여부가 드러나지 않는다.

#498-S3 글 삭제 [테스트] (고침 #361-S14: 신고 스냅샷이 가리키는 이미지 파일은 남긴다)
- Given S1의 신고가 있다
- When  B가 글 7을 지우고, media 작업 처리와 정리 작업(`CleanupMediaUseCase`, 24시간 지난 고아 파일 정리 포함)이 돈다
- Then  11, 12는 `RETAINED`이고 원본·썸네일 파일이 남는다

#498-S4 신고 없는 이미지 [테스트]
- Given 신고되지 않은 글 9에 이미지 21이 있다
- When  작성자가 글 9를 지우고 media 작업 처리가 돈다
- Then  21은 지금처럼 `DELETING`을 거쳐 `DELETED`가 되고 파일이 지워진다

#498-S5 작성자에게는 같게 보인다 [테스트]
- Given S3의 `RETAINED` 자산 11과 S4의 `DELETED` 자산 21
- When  각 업로더가 `GET /api/v1/media/{assetId}`, 미리보기·썸네일, `DELETE /api/v1/media/{assetId}`를 요청한다
- Then  11과 21의 상태 코드와 응답 본문의 상태 값이 같다. 상태는 `DELETED`, 미리보기·썸네일은 404, 삭제는 `DELETED`일 때와 같은 응답이다

## 3. 접수 중에도 보존하기 (#498-R3)
신고 접수가 커밋되기 전에 작성자가 이미지를 빼거나 글을 지워도, 신고가 읽은 이미지 파일은 지워지지 않는다. 작성자는 신고를 기다리지 않는다.

#498-S6 신고가 읽은 뒤 글 수정·삭제가 먼저 커밋 [테스트]
- Given 글 7에 이미지 11, 12가 이 순서로 붙어 있다
- When  신고 접수가 이미지를 잠그고 글과 이미지 목록을 읽은 뒤 멈춘 사이, 작성자가 이미지 11을 빼고 글을 고쳐 커밋한다. 별도 트랜잭션에서 글을 삭제하는 경우도 같은 순서로 확인한다
- When  신고 커밋 전에 media 작업 처리가 돈다
- Then  작성자의 수정·삭제는 기다리지 않고 커밋되고 11은 `DELETING`이다. 작업 처리는 11의 잠금을 얻지 못해 작업을 실패로 세지 않고 다시 예약하며, 파일은 남는다
- Then  신고는 201이고 제목·본문·카테고리·버전은 신고가 읽은 판이다. 11, 12가 순서대로 저장된다
- Then  신고가 커밋된 뒤 작업 처리가 다시 돌면 11은 `RETAINED`이고 파일이 남는다. 글을 삭제한 경우 운영 목록의 대상 상태는 `DELETED`다

#498-S7 이미지를 붙잡은 신고가 실패 [테스트]
- Given S6처럼 신고가 11을 잠근 사이 작성자가 11을 빼고 커밋했다
- When  신고 접수가 저장 단계에서 실패해 롤백되고, media 작업 처리가 다시 돈다
- Then  11은 `DELETED`가 되고 파일이 지워진다. 남는 행이 없다

#498-S8 작성자 트랜잭션이 커밋되기 전에 신고 [테스트]
- Given 작성자가 글 7에서 이미지 11을 빼는 트랜잭션을 진행 중이고, 아직 커밋하지 않았다
- When  A가 글 7을 신고한다
- Then  신고는 작성자를 기다리지 않고, 마지막으로 커밋된 판(11, 12 포함)으로 201을 받는다. 작성자도 신고를 기다리지 않는다
- Then  작성자가 커밋한 뒤 작업 처리가 돌면 11은 `RETAINED`다

#498-S9 삭제 작업이 파일을 지우는 중에 신고 [테스트]
- Given 작성자가 글 7에서 이미지 11을 빼고 커밋했고, media 작업 처리가 11의 잠금을 얻어 파일을 지우는 중이다
- When  A가 글 7을 신고한다
- Then  신고는 작업 처리가 끝날 때까지 기다린 뒤 글을 읽는다. 11은 이미 글에 없으므로 스냅샷에는 12만 저장되고 201이다
- Then  캡처 시각은 신고가 글을 읽기 직전이다

## 범위 밖
- 관리자 상세에서 스냅샷 이미지 보기와 관리자 이미지 경로: 관리자 상세(#92)에서 다룬다
- 처리 1년 뒤 스냅샷 정리 때 이미지 행 지우기: 스냅샷 정리 작업에서 함께 한다. 그때 더는 신고가 가리키지 않는 `RETAINED` 자산의 파일도 지운다. 그 작업이 생기기 전까지 `RETAINED` 파일은 남는다
- 댓글 신고의 이미지: 댓글에 사진이 없다(#365 범위 밖)

## 작업 순서
1. 신고 대상에 이미지 id를 싣고 스냅샷에 저장하기 — S1의 스냅샷 부분, S2
   - 파일: community `GetPostForReportService`와 `PostForReportResult`(이미지 id 목록), report `ReportTarget`·`Report`, `PostReportTargetAdapter`, 스냅샷 이미지 엔티티와 테이블(신고 id, asset id, 순서, asset id 인덱스), `ReportPersistenceAdapter`
   - 글 본문·버전과 이미지 목록을 한 번의 조회로 읽는다. 따로 읽으면 그 사이 작성자가 커밋해 이전 판 본문과 새 이미지 목록이 섞인다
   - 스냅샷 이미지 테이블은 `post_attachment`처럼 `media_assets`에 FK를 두지 않는다. FK가 있으면 신고의 INSERT가 자산 행에 `FOR KEY SHARE`를 걸어, 작성자의 참조 해제(`findForUpdate`)가 신고 커밋을 기다린다
   - 확인: `./gradlew test --tests 'com.pawmento.report.domain.*'`, `ReportScenarioTest`의 #498-S1 스냅샷 부분·S2 (원격 Docker)
2. 삭제 작업이 신고 이미지를 보존하기 — S1의 보존 부분, S3, S4, S5
   - 파일: report `HasReportSnapshotAttachmentUseCase`(port/in)와 서비스, media `MediaUploadStatus`(`RETAINED`)·`MediaAsset`, `ProcessMediaWorkService`·`MediaWorkTransactions`, 저장 키 확인(`MediaPersistenceAdapter.contains`), 업로더 응답(`MediaUploadController`, `DeleteMediaUploadService`)
   - 작업 처리는 DELETE 작업에서 한 트랜잭션 안에 신고 스냅샷 참조를 확인하고, 참조가 있으면 파일을 지우지 않고 `RETAINED`로, 없으면 지금처럼 파일을 지우고 `DELETED`로 바꾼다
   - 고아 파일 정리는 `RETAINED` 자산의 저장 키도 남긴다. 지금 `contains`는 `DELETED`가 아닌 자산만 세므로 `RETAINED`를 따로 두지 않으면 보존 파일이 지워진다
   - 업로더에게는 `RETAINED`를 `DELETED`와 같게 보인다. 재첨부는 지금처럼 `READY`가 아니어서 거절된다
   - `isReferenced`는 바꾸지 않는다. 작성자 쪽 참조 해제·업로드 삭제·정리 예약은 지금 코드 그대로다
   - 확인: `ReportScenarioTest`의 #498-S1, `PostAttachmentScenarioTest`의 #498-S3·S4, `MediaUploadScenarioTest`의 #498-S5 (원격 Docker)
   - `PostAttachmentScenarioTest`의 #361-S14가 #498 대신 직접 넣던 독립 참조를 실제 신고로 바꾼다
3. 접수 중 보호 — S6~S9
   - 파일: report 접수 서비스(잠금과 다시 읽기), media 작업 처리와 잠금 포트
   - 신고: 이미지 id를 먼저 조회하고, id 오름차순으로 공유 권고 잠금(`pg_advisory_xact_lock_shared`)을 잡은 뒤 글과 이미지 목록을 한 번에 다시 읽는다. 잠그지 않은 id가 목록에 있으면 그 id도 잠그고 다시 읽는다. 잠금을 얻은 뒤 다시 읽은 것이 신고가 읽은 시점이므로, 캡처 시각도 그 직전에 정한다. 다시 읽은 결과가 지운 글이면 404다
   - 작업 처리: DELETE 작업을 처리할 때 같은 키의 배타 권고 잠금을 기다리지 않고 시도한다(`pg_try_advisory_xact_lock`). 얻지 못하면 실패로 세지 않고 짧은 간격으로 다시 예약한다. 얻으면 별도 SQL 문장으로 스냅샷 참조를 확인한 뒤 2단계대로 보존하거나 지운다. 잠금을 쥔 동안 파일을 지우므로 파일 삭제가 트랜잭션 안에 들어간다. 커밋이 실패하면 `DELETING`으로 남아 다시 시도하므로, 이미 지운 파일을 다시 지워도 실패하지 않게 한다
   - 확인: `ReportConcurrentCreateTest`에서 #112-S13의 Hooks와 `Thread.join` 순서로 #498-S6의 수정·삭제, 롤백으로 #498-S7, 작성자 트랜잭션을 커밋 전에 멈춰 #498-S8, 작업 처리를 잠금 안에서 멈춰 #498-S9를 확인한다 (원격 Docker)

## 정한 것
- 신고 당시 이미지 참조는 스냅샷이 남아 있는 동안 보존한다. 작성자가 수정하거나 삭제할 때는 글의 참조만 해제한다. [피드 계획 Q2 및 #497 리뷰](https://github.com/likelion-backendschool-9th/pawmento/pull/497)
- 이미지는 처리 완료 또는 기각 시점부터 1년간 보관한다. 스냅샷 정리 때 해당 신고의 이미지 참조를 해제하며, PENDING 신고는 참조를 유지한다. [관리자 계획 Q4](../admin/report-management.md#q4--접수-스냅샷과-운영-상세)
- 신고 여부는 작성자에게 드러나지 않는다. 그래서 작성자 쪽 경로(참조 해제, 업로드 삭제, 정리 예약)는 바꾸지 않고, 파일을 실제로 지우는 삭제 작업에서만 신고 스냅샷을 확인한다. 보존한 자산은 내부 상태 `RETAINED`로 두고 업로더에게는 `DELETED`로 보인다. [PR #522 리뷰](https://github.com/likelion-backendschool-9th/pawmento/pull/522)
- 접수 중 보호는 권고 잠금으로 한다. 신고가 공유 잠금을 쥐는 동안 삭제 작업은 그 파일을 지우지 않고 미룬다. 작성자는 권고 잠금을 잡지 않으므로 신고를 기다리지 않고, 신고도 작성자를 기다리지 않는다(#112-S13). 신고가 기다리는 경우는 삭제 작업이 파일을 지우는 동안뿐이다(#498-S9). 신고가 실패해도 치울 행이 없다. 다른 방식을 고르지 않은 이유:
  - 작성자 쪽에서 삭제 예약을 건너뛰는 방식: 신고된 이미지만 `READY`로 남아 업로드 삭제 응답(202와 409)과 상태 조회가 신고 유무에 따라 달라진다. 작성자 트랜잭션이 배타 잠금을 먼저 얻으면 신고가 작성자를 기다린다
  - 보호 행을 먼저 커밋하는 방식: 이미지 목록을 읽은 뒤 보호 행이 커밋되기 전에 작성자 삭제가 커밋되는 틈이 남고, 신고 실패·서버 중단 때 남는 보호 행을 회수해야 한다
  - 신고 커밋까지 글이나 자산 행을 잠그는 방식: 작성자의 수정·삭제가 신고 커밋을 기다려 #112-S13이 깨진다

## 가정
- 스냅샷에는 asset id와 순서만 둔다. 파일을 복사하지 않는다. 한 이미지를 여러 신고가 가리켜도 파일은 하나다.
- 신고자는 이미지 업로더가 아니므로 media의 소유권 검사(`LockMediaReferencesUseCase`)를 거치지 않는다.
- 작성자가 신고 도중 이미지를 계속 바꿔 다시 읽기가 3번을 넘으면 접수를 409로 끝내고 다시 신고하게 한다.
- 잠금이 바빠 미룬 DELETE 작업은 5초 뒤 다시 시도한다. 신고 트랜잭션은 짧으므로 대부분 다음 시도에서 끝난다.
- 삭제 작업을 처리하는 모든 서버 인스턴스가 3단계의 잠금 규칙을 쓴 뒤에 신고 이미지 저장을 켠다.

## 참고
- 작성자의 글 수정·삭제는 `PostPersistenceAdapter.update`에서 `flush()`하므로 `posts` UPDATE가 첨부·media 조회보다 먼저 DB에 나간다.
- 고아 파일 정리(`VolumeMediaUploadAdapter.collect`)는 `MediaPersistenceAdapter.contains`가 참인 저장 키만 남긴다. 이 조회는 `status <> 'DELETED'`인 자산만 센다.
- 지금 작업 처리의 실패 재시도 간격은 5초부터 두 배씩 늘어 최대 1시간이다(`MediaPolicy.retryDelay`). 잠금 바쁨을 실패로 세면 보존 확인이 그만큼 늦어지고 `log.error`가 남는다.
- PostgreSQL 권고 잠금은 키만 같으면 서로 막는다. media는 업로드 수 제한에 `hashtextextended('media-upload:' || …)` 키를 쓰므로, 신고 이미지 잠금은 `'report-media:'` 접두어로 키를 만든다. asset id가 `bigint`라 두 정수 키 형식은 쓰지 않는다. 해시가 겹치면 삭제를 한 번 미룰 뿐 파일을 잘못 지우지는 않는다. [PostgreSQL Advisory Lock Functions](https://www.postgresql.org/docs/current/functions-admin.html#FUNCTIONS-ADVISORY-LOCKS)
- 배타 잠금을 얻은 뒤 스냅샷 참조는 별도 문장으로 조회한다. `READ COMMITTED`에서 한 문장의 스냅샷은 문장 시작 때 정해지므로, 잠금 시도와 조회를 한 문장에 넣으면 막 커밋된 신고를 놓칠 수 있다.
