# 신고 스냅샷에 글 이미지 남기기

관련 이슈: [#498](https://github.com/likelion-backendschool-9th/pawmento/issues/498)

## 한눈에
- 끝나면: 글을 신고하면 그때 붙어 있던 이미지 id가 순서대로 신고 스냅샷에 남는다. 작성자가 글을 지우거나 이미지를 빼도, 신고가 가리키는 이미지 파일은 media가 지우지 않는다.
- 결정 필요: 없음
- 규모: 3단계. 글에 이미지 붙이기(#361 6단계)는 #501로 이미 develop에 있으므로, 이 작업이 끝나기 전까지는 신고된 글을 지우면 이미지도 지워진다(#361-S14)

## 1. 접수 때 이미지 남기기 (#498-R1)
글을 신고하면 그 순간 글에 붙은 이미지 id를 순서대로 신고 스냅샷에 저장한다.

#498-S1 정상 [테스트]
- Given 회원 B가 쓴 글 7에 이미지 11, 12가 이 순서로 붙어 있다
- When  회원 A가 `POST /api/v1/reports`에 `{"targetType":"POST","targetId":7,"reasonType":"HARMFUL"}`을 보낸다
- Then  201이고 그 신고의 스냅샷 이미지로 (11, 순서 0), (12, 순서 1)이 저장된다
- When  B가 글 7의 이미지를 `[12]`로 바꾼다
- Then  신고 스냅샷의 이미지 id는 11, 12 그대로다. 글에서 빠진 11의 자산은 `READY`이고 삭제 작업이 등록되지 않는다

#498-S2 이미지 없는 글 [테스트]
- Given 이미지가 없는 글 8
- When  A가 글 8을 신고한다
- Then  201이고 그 신고의 스냅샷 이미지는 없다

## 2. 신고가 이미지를 붙잡기 (#498-R2)
신고 스냅샷이 가리키는 이미지는 글에서 빠져도 media가 지우지 않는다. 신고 접수가 커밋되기 전에 작성자가 이미지를 빼거나 글을 지워도 마찬가지다.

#498-S3 글 삭제 [테스트] (고침 #361-S14: 신고 스냅샷이 가리키는 이미지는 남긴다)
- Given S1의 신고가 있다
- When  B가 글 7을 지운다
- Then  글 7의 이미지 참조는 풀리지만 자산 11, 12는 `READY`이고 삭제 작업이 등록되지 않는다
- Then  미연결 기한이 지난 뒤 media 정리 작업(`CleanupMediaUseCase`)과 작업 처리(`ProcessMediaWorkUseCase`)를 돌려도 11, 12의 파일이 남는다

#498-S4 신고 없는 이미지 [테스트]
- Given 신고되지 않은 글 9에 이미지 21이 있다
- When  작성자가 글 9를 지운다
- Then  자산 21은 지금처럼 `DELETING`이 되고 삭제 작업이 등록된다

#498-S5 신고가 읽은 뒤 글 수정·삭제가 먼저 커밋 [테스트]
- Given 글 7에 이미지 11, 12가 이 순서로 붙어 있다
- When  신고 접수가 이미지를 잠그고 글과 이미지 목록을 읽은 뒤 멈춘 사이, 작성자가 이미지 11을 빼고 글을 고쳐 커밋한다. 별도 트랜잭션에서 글을 삭제하는 경우도 같은 순서로 확인한다
- When  신고 커밋 전에 media 작업 처리가 실행된 뒤 신고 접수가 이어진다
- Then  작성자의 수정·삭제는 기다리지 않고 커밋되며, 11은 `READY`이고 삭제 작업이 등록되지 않는다
- Then  신고는 201이고 제목·본문·카테고리·버전·캡처 시각은 #112-S13을 따른다. 신고가 읽은 이미지 11, 12가 순서대로 저장되고 두 파일이 남는다
- Then  글을 삭제한 경우 운영 목록의 대상 상태는 `DELETED`다

#498-S6 이미지를 붙잡은 신고가 실패 [테스트]
- Given 신고 접수가 글 7의 이미지 11, 12를 읽은 사이 작성자가 11을 빼고 커밋해, 11의 삭제 예약이 건너뛰어졌다
- When  신고 접수가 저장 단계에서 실패해 롤백된다
- Then  11은 참조가 없는 `READY` 자산으로 남고, 미연결 기한이 지나면 정리 작업이 지금처럼 삭제 작업을 등록한다

#498-S7 작성자 트랜잭션이 진행 중일 때 신고 [테스트]
- Given 작성자가 글 7에서 이미지 11을 빼거나 글을 지우는 트랜잭션을 진행 중이고, 아직 커밋하지 않았다
- When  A가 글 7을 신고한다
- Then  신고는 작성자 트랜잭션이 끝날 때까지 기다린 뒤 글을 읽는다. 작성자는 신고를 기다리지 않는다
- Then  작성자가 글을 지웠으면 신고는 404다. 고쳤으면 신고는 고친 판을 저장하고, 캡처 시각은 그 판의 수정 시각보다 뒤다

## 범위 밖
- 관리자 상세에서 스냅샷 이미지 보기와 관리자 이미지 경로: 관리자 상세(#92)에서 다룬다
- 처리 1년 뒤 스냅샷 정리 때 이미지 행 지우기: 스냅샷 정리 작업에서 함께 한다. 행이 지워지면 media 정리 작업이 남은 파일을 지운다
- 댓글 신고의 이미지: 댓글에 사진이 없다(#365 범위 밖)

## 작업 순서
1. 신고 대상에 이미지 id 싣기 — S2
   - 파일: community `GetPostForReportService`와 `PostForReportResult`(이미지 id 목록), report `ReportTarget`·`Report`, `PostReportTargetAdapter`
   - 글 본문·버전과 이미지 목록을 한 번의 조회로 읽는다. 따로 읽으면 그 사이 작성자가 커밋해 이전 버전 본문과 새 이미지 목록이 섞인다
   - 확인: `./gradlew test --tests 'com.pawmento.report.domain.*'`, `ReportScenarioTest`의 #498-S2 (원격 Docker)
2. 스냅샷 이미지 저장과 커밋 뒤 보호 — S1, S3, S4
   - 파일: 스냅샷 이미지 엔티티와 테이블(신고 id, asset id, 순서, asset id 인덱스), `ReportPersistenceAdapter`, report `HasReportSnapshotAttachmentUseCase`(port/in)와 서비스, media `MediaReferenceAdapter`, 정리 후보 조회(`MediaPersistenceAdapter`)
   - 스냅샷 이미지 테이블은 `post_attachment`처럼 `media_assets`에 FK를 두지 않는다. FK가 있으면 신고의 INSERT가 자산 행에 `FOR KEY SHARE`를 걸어, 작성자의 참조 해제(`findForUpdate`)가 신고 커밋을 기다린다
   - 정리 후보 조회는 스냅샷이 가리키는 자산을 `LIMIT` 전에 뺀다. 그러지 않으면 보존 중인 자산이 한 번에 고르는 후보를 차지해 다른 자산 정리가 밀린다
   - 확인: `ReportScenarioTest`의 #498-S1, `PostAttachmentScenarioTest`의 #498-S3·S4 (원격 Docker)
   - `PostAttachmentScenarioTest`의 #361-S14가 #498 대신 직접 넣던 독립 참조를 실제 신고로 바꾼다
3. 커밋 전 보호 — S5, S6, S7
   - 파일: report 접수 서비스(잠금과 다시 읽기), media `ChangeMediaReferencesService`·`MediaCleanupTransactions`·`DeleteMediaUploadService`와 잠금 포트
   - 신고: 이미지 id를 먼저 조회하고, id 오름차순으로 공유 권고 잠금(`pg_advisory_xact_lock_shared`)을 잡은 뒤 글과 이미지 목록을 한 번에 다시 읽는다. 잠그지 않은 id가 목록에 있으면 그 id도 잠그고 다시 읽는다. 잠금을 얻은 뒤 다시 읽은 것이 신고가 읽은 시점이므로, 캡처 시각도 그 직전에 정한다. 다시 읽은 결과가 지운 글이면 404다
   - media: 자산을 `DELETING`으로 바꾸기 직전에 같은 키의 배타 권고 잠금을 기다리지 않고 시도한다(`pg_try_advisory_xact_lock`). 얻지 못하면 참조 수만 줄이고 삭제 예약을 건너뛴다. 얻으면 별도 SQL 문장으로 `isReferenced`를 다시 확인한 뒤 예약한다. 업로드 삭제는 얻지 못하면 첨부 충돌로 응답한다
   - 확인: `ReportConcurrentCreateTest`에서 #112-S13의 Hooks와 `Thread.join` 순서로 #498-S5의 수정·삭제를, 롤백으로 #498-S6을, 작성자 트랜잭션을 커밋 전에 멈춰 #498-S7을 확인한다 (원격 Docker)

## 정한 것
- 신고 당시 이미지 참조는 스냅샷이 남아 있는 동안 보존한다. 작성자가 수정하거나 삭제할 때는 글의 참조만 해제한다. [피드 계획 Q2 및 #497 리뷰](https://github.com/likelion-backendschool-9th/pawmento/pull/497)
- 이미지는 처리 완료 또는 기각 시점부터 1년간 보관한다. 스냅샷 정리 때 해당 신고의 이미지 참조를 해제하며, PENDING 신고는 참조를 유지한다. [관리자 계획 Q4](../admin/report-management.md#q4--접수-스냅샷과-운영-상세)
- 커밋된 스냅샷의 보호는 `MediaReferenceAdapter.isReferenced`가 report의 `HasReportSnapshotAttachmentUseCase`로 확인한다. 일기·질문 답변·프로필 사진·글 첨부와 같은 방식이다. 신고는 `referenceCount`를 올리지 않는다. (media 담당 확인, 2026-12-03)
- 커밋 전 보호는 권고 잠금으로 한다. 신고가 공유 잠금을 쥐는 동안 media는 그 자산의 삭제 예약을 건너뛴다. 작성자는 기다리지 않으므로 #112-S13의 접수 순서가 그대로이고(신고는 이미지를 잠근 뒤 읽은 시점을 기준으로 한다. 진행 중인 작성자 트랜잭션은 신고가 기다린다, #498-S7), 신고가 실패해도 치울 행이 없다. 다른 방식을 고르지 않은 이유:
  - 보호 행을 먼저 커밋하는 방식: 이미지 목록을 읽은 뒤 보호 행이 커밋되기 전에 작성자 삭제가 커밋되면 자산이 이미 `DELETING`이고, 되돌리는 기능이 없다. 신고 실패·서버 중단 때 남는 보호 행을 회수해야 한다
  - 신고 커밋까지 글이나 자산 행을 잠그는 방식: 작성자의 수정·삭제가 신고 커밋을 기다려 #112-S13이 깨진다
  - 삭제 작업을 늦추는 방식: 그동안 자산이 `DELETING`에 남아 S1·S3과 어긋나고, 신고 없는 글의 삭제(S4)도 바뀐다

## 가정
- 스냅샷에는 asset id와 순서만 둔다. 파일을 복사하지 않는다. 한 이미지를 여러 신고가 가리켜도 파일은 하나다.
- 신고자는 이미지 업로더가 아니므로 media의 소유권 검사(`LockMediaReferencesUseCase`)를 거치지 않는다.
- 작성자가 신고 도중 이미지를 계속 바꿔 다시 읽기가 3번을 넘으면 접수를 409로 끝내고 다시 신고하게 한다.
- 삭제를 예약하는 모든 서버 인스턴스가 3단계의 잠금 규칙을 쓴 뒤에 신고 이미지 저장을 켠다.

## 참고
- media는 참조 해제(`ChangeMediaReferencesService`), 정리 예약(`MediaCleanupTransactions`), 작업 처리(`ProcessMediaWorkService`), 업로드 삭제(`DeleteMediaUploadService`)에서 `isReferenced`를 확인한다. 커밋 전 스냅샷 행은 다른 트랜잭션에 보이지 않으므로 이 조회만으로는 #498-S5를 막지 못한다.
- 작성자의 글 수정·삭제는 `PostPersistenceAdapter.update`에서 `flush()`하므로 `posts` UPDATE가 첨부·media 조회보다 먼저 DB에 나간다.
- PostgreSQL 권고 잠금은 키만 같으면 서로 막는다. media는 업로드 수 제한에 `hashtextextended('media-upload:' || …)` 키를 쓰므로, 신고 이미지 잠금은 `'report-media:'` 접두어로 키를 만든다. asset id가 `bigint`라 두 정수 키 형식은 쓰지 않는다. 해시가 겹치면 삭제 예약을 한 번 건너뛸 뿐 파일을 잘못 지우지는 않는다. [PostgreSQL Advisory Lock Functions](https://www.postgresql.org/docs/current/functions-admin.html#FUNCTIONS-ADVISORY-LOCKS)
- 배타 잠금을 얻은 뒤 `isReferenced`는 별도 문장으로 조회한다. `READ COMMITTED`에서 한 문장의 스냅샷은 문장 시작 때 정해지므로, 잠금 시도와 조회를 한 문장에 넣으면 막 커밋된 신고를 놓칠 수 있다.
