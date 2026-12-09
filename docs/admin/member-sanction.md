# 관리자 회원 기간 정지와 정지 중 쓰기 제한

[이슈 #1017](https://github.com/likelion-backendschool-9th/pawmento/issues/1017) · [회원 조회 합의 기준 #645-R2](README.md#645-r2-회원-조회) · [회원 기본 조회 #665](member-lookup.md) · [목록·소유 수·관련 신고 #748](member-pets-reports.md) · [이용약관 제12조](../legal/service-terms.md)

## 한눈에

- 끝나면: 관리자가 실제 `/admin/members`에서 회원을 찾아 기간(3일·7일·30일)과 사유를 적어 정지하고, 기간 중에 사유를 적어 해제할 수 있다. 정지 중인 회원을 찾으면 기본 정보에 ‘정지 중’ 표시가 보인다. 정지된 회원은 로그인과 자기 기록은 그대로 쓰지만, 커뮤니티 글·댓글 쓰기와 고치기, 좋아요, 신고를 하면 정지가 끝나는 시각과 사유를 담은 403 안내를 받는다. 정지되면 회원에게 사유·끝나는 시각·이의 신청 경로를 담은 메일이 가고, 마이페이지에도 같은 내용이 보인다. 기간이 지나면 따로 처리하지 않아도 풀린다. 관리자는 회원 조회에서 지금 정지 상태와 지난 정지·해제 이력을 본다. 정지 API는 쓰기 제한(R3)이 배포된 것을 확인한 뒤 서버 스위치로 연다.
- 결정 필요: 다른 담당 확인 세 가지. 아래 [확인할 것](#확인할-것)에 둔다.
- 규모: 백엔드 PR 2개(member·admin, community·report), 프론트 PR 1개.

## 요구사항

### #1017-R1 정지하기

- `POST /api/v1/admin/members/suspensions`는 JSON 본문 `{"memberId": "101", "days": 7, "reason": "광고 글 반복 게시"}`를 받는다. 회원 ID는 회원 조회(#665-R1)처럼 주소에 두지 않고 본문으로 받는다(nginx 오류 로그에 회원 식별자가 남지 않게).
- `days`는 1~365 정수다. 화면은 3·7·30일만 고르게 하지만 서버는 범위만 확인한다. 정지는 요청을 처리한 시각에 시작하고 `days × 24시간` 뒤에 끝난다.
- `reason`은 앞뒤 공백을 지운 뒤 1~500자다. 이 사유는 정지된 회원에게 그대로 보인다(R3). 관리자 메모가 아니라 회원에게 알리는 문구라는 것을 화면에 적는다.
- 성공하면 201과 새 정지(`suspensionId`, `startsAt`, `endsAt`, `reason`, `suspendedBy`)와 `mailSent`(회원에게 메일을 보냈는지)를 돌려준다. ID는 십진 문자열, 시각은 UTC ISO-8601이다.
- 다음은 거절한다.
  - 지금 정지 중인 회원: 409 `CONFLICT`, ‘이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요.’ 기간을 늘리거나 줄이려면 해제하고 새로 정지한다.
  - 관리자 계정: 409 `CONFLICT`, ‘관리자 계정은 정지할 수 없어요.’ 관리자가 자기 자신을 정지하는 경우도 여기에 걸린다.
  - 회원 기본 조회(#665-R1)에서 찾을 수 없는 회원(보관 기한이 지난 탈퇴, 동의 거절 탈퇴, 하드 삭제, 없는 ID): 404 `NOT_FOUND`.
  - 입력 오류: 400 `VALIDATION`. `memberId`가 #665-R1 범위 밖이거나 문자열이 아님, `days`가 1~365 정수가 아님, `reason`이 비었거나 500자를 넘음, JSON이 깨짐. `Content-Type: application/json`이 아니면 415다.
- 탈퇴 처리 중(보관 기한 안)인 회원은 정지할 수 있다. 복구하면 남은 기간 동안 정지가 이어진다.
- 같은 회원에 대한 두 정지 요청이 동시에 와도 정지는 하나만 생긴다. member가 회원 행을 잠그고 지금 정지가 있는지 확인한 뒤 저장한다. 지금 정지인지와 새 정지의 시작 시각은 잠금을 얻은 뒤의 시각으로 정한다. 잠금을 기다리는 사이 앞 정지가 끝났으면 새 정지를 받는다. (고침 #1035: PR #1040 리뷰)
- 정지하기는 서버 스위치 `pawmento.member.suspension.enabled`(`${PAWMENTO_MEMBER_SUSPENSION_ENABLED:false}`, `compose.yaml`도 기본 `false`로 넘김)가 켜져 있을 때만 받는다. 꺼져 있으면 409 `CONFLICT`, ‘이용 정지는 아직 쓸 수 없어요.’이고 정지를 저장하지 않으며 메일도 보내지 않는다. 해제와 조회(R2·R4)는 스위치와 관계없이 열려 있다(꺼져 있으면 정지가 없다). 켜는 조건은 [작업 순서](#작업-순서) 4다. 1단계 API가 먼저 배포돼도 쓰기 제한(R3) 없이 정지가 접수되지 않게 하기 위해서다. (PR #1018 리뷰)
- 정지를 저장한 뒤 회원에게 메일을 보낸다(R7). 메일을 보내지 못해도 정지는 그대로이고, 응답의 `mailSent`가 false다. 관리자는 R7의 ‘메일 다시 보내기’로 다시 보낸다.

### #1017-R2 해제하기

- `POST /api/v1/admin/members/suspensions/lift`는 `{"memberId": "101", "suspensionId": "5", "reason": "오신고 확인"}`를 받는다. 지금 보고 있는 정지를 해제한다. 해제하면 바로 쓰기가 다시 된다. 정지 행을 잠근 뒤의 시각으로 지금 정지인지와 해제 시각을 정하므로, 잠금을 기다리는 사이 기간이 끝났으면 아래 409다. (고침 #1035: PR #1040 리뷰)
- `suspensionId`가 그 회원의 지금 정지가 아니면(이미 해제됨, 기간이 끝남, 다른 관리자가 해제하고 새로 정지함) 409 `CONFLICT`, ‘이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.’다. 화면은 정지 상태를 다시 읽는다.
- 해제 사유 `reason`은 앞뒤 공백을 지운 뒤 1~500자다. 관리자만 보는 기록이고 회원에게는 보이지 않는다. 비었거나 넘으면 400 `VALIDATION`이다.
- 성공하면 200과 해제한 정지(R1의 필드에 `liftedAt`, `liftedBy`, `liftReason`)를 돌려준다.
- 그 밖의 입력 오류·권한·없는 회원은 R1과 같다.

### #1017-R3 정지 중 쓰기 제한

- 정지 중인 회원의 다음 요청은 403 `MEMBER_SUSPENDED`로 거절한다.

| 기능 | 요청 |
| --- | --- |
| 글 쓰기·고치기 | `POST /posts`, `PUT /posts/{postId}` |
| 댓글 쓰기·고치기 | `POST /posts/{postId}/comments`, `PUT /posts/{postId}/comments/{commentId}` |
| 좋아요 누르기 | `PUT /posts/{postId}/like` |
| 신고하기 | `POST /reports` |

- 문구는 끝나는 시각(한국 시간)과 사유를 담는다: ‘이용이 제한된 계정이라 2026.12.16 14:00까지 글·댓글·좋아요·신고를 할 수 없어요. 사유: 광고 글 반복 게시. 이의가 있으면 문의하기나 문의 이메일(pawmentoteam@gmail.com)로 알려 주세요.’ 메일 주소는 약관의 문의 이메일(프론트 `LEGAL_CONTACT_EMAIL`)과 같아야 한다. 백엔드에는 이 값을 둔 설정이 없으므로 1단계에서 `pawmento.legal.contact-email`(기본 `pawmentoteam@gmail.com`)을 더해 거절 안내와 정지 메일이 함께 쓴다. 이용약관 제12조 ②의 ‘이유와 기간을 알린다’는 정지할 때 보내는 메일과 마이페이지 표시(R7)로 채우고, 이 거절 안내는 쓰려고 할 때 다시 알려 주는 것이다. (PR #1018 리뷰)
- 다음은 막지 않는다: 로그인, 커뮤니티 읽기, 자기 글·댓글 지우기, 좋아요 취소, 북마크, 일기·질문 답변·산책·반려동물·가족·엽서 등 자기 기록, 닉네임 바꾸기, 문의하기, 탈퇴. 지우기와 좋아요 취소는 남에게 보이는 것을 늘리지 않고, 문의하기는 이의 신청 통로라서 남긴다.
- 정지 여부는 요청을 처리할 때 다시 읽는다. 끝나는 시각이 지난 정지와 해제된 정지는 막지 않는다. 기간이 끝났다고 따로 행을 바꾸는 작업은 없다.
- 확인 순서: 커뮤니티는 기존 반려동물 보유 확인(`CommunityAccess`, #790) 뒤에 정지를 본다. 반려동물이 없으면 지금처럼 `PET_REQUIRED`다. 신고는 대상 확인보다 먼저 정지를 본다.
- 정지 확인과 쓰기는 같은 잠금 안에 있지 않다. 정지가 커밋되기 직전에 시작한 쓰기는 성공할 수 있다. 이 짧은 겹침은 받아들인다.

### #1017-R4 정지 상태와 이력 조회

- `POST /api/v1/admin/members/suspensions/history`는 `{"memberId": "101"}`를 받아 `{"active": {...} | null, "items": [...]}`를 돌려준다.
  - `active`는 지금 정지(해제되지 않았고 끝나는 시각 전)다. 없으면 null이다.
  - `items`는 그 회원의 정지를 `suspensionId` 내림차순으로 최근 50건까지 준다. 항목은 `suspensionId`, `startsAt`, `endsAt`, `reason`, `suspendedBy`, `liftedAt`(해제 안 했으면 null), `liftedBy`·`liftReason`(같음), `noticeAttemptedAt`(마지막으로 정지 메일을 보내려 한 시각, 아직이면 null), `noticeSentAt`(정지 메일을 보낸 시각, 아직이면 null), `noticeFailedAt`(마지막 시도를 메일 서버가 받지 않은 것을 확인한 시각, 없으면 null. 새 시도를 시작하면 지운다 (고침 #1035: PR #1040 재리뷰))다. (고침 #1035: PR #1040 리뷰) 지금 정지도 `items`에 들어 있다.
  - 50건을 넘는 이력은 이번에 보이지 않는다. 페이지는 두지 않는다.
- 회원을 찾을 수 없으면 404다. 정지 이력이 없으면 `{"active": null, "items": []}`다.
- 네 API(R1·R2·R4와 R7의 메일 다시 보내기) 모두 요청마다 현재 DB 역할로 관리자인지 확인한다. 비로그인 401, 일반 회원과 역할이 회수된 관리자 세션 403이다. [공통 권한 기준](dashboard.md#645-r5-관리자-권한과-응답)

### #1017-R5 회원 조회 화면의 이용 정지

- 실제 `/admin/members`에서 회원을 찾으면 소유 수·관련 신고 아래에 ‘이용 정지’ 영역을 연다. R4로 상태를 읽는다.
- 정지 중이 아니면: 기간(3일·7일·30일, 기본 7일)과 ‘회원에게 보이는 사유’ 입력, ‘정지’ 버튼을 둔다. 저장 전 확인 창은 두지 않는다. 사유는 앞뒤 공백을 지워 1~500자일 때만 요청하고, 아니면 ‘정지 사유는 1~500자로 입력해 주세요.’다.
- 정지 중이면: ‘정지 중’, 끝나는 시각(한국 시간), 사유, 처리한 관리자 ID와 ‘해제 사유’ 입력, ‘정지 해제’ 버튼을 둔다. 해제 사유도 앞뒤 공백을 지워 1~500자일 때만 요청하고, 아니면 ‘해제 사유는 1~500자로 입력해 주세요.’다. 정지 메일 상태도 보인다: 보냈으면 ‘안내 메일 보냄 · 시각’, 마지막 시도가 실패했으면 ‘안내 메일을 보내지 못했어요’, 시도 뒤 결과가 없으면(`noticeAttemptedAt`은 있고 `noticeSentAt`·`noticeFailedAt`이 없음 (고침 #1035: PR #1040 재리뷰)) ‘안내 메일 보내는 중이거나 결과를 확인하지 못했어요’다. (고침 #1035: PR #1040 리뷰) 보내지 않은 동안에는 ‘메일 다시 보내기’ 버튼을 둔다(R7). 처음 발송 중에 눌러도 같은 발송 절차라 메일은 한 통만 간다. 회원의 이메일 주소는 보이지 않는다.
- 정지·해제가 성공하면 R4를 다시 읽어 상태와 이력을 바꾼다. 409면 서버 문구를 보이고 R4를 다시 읽는다. 400은 서버 문구를 보이고 입력을 남긴다. 그 밖(5xx·네트워크)은 ‘일시적으로 저장하지 못했어요. 다시 시도해 주세요.’이고 입력을 남긴다.
- 401·403은 관련 신고(#748-R3)처럼 회원 결과를 비우고 로그인·권한 안내로 바꾼다. 404면 ‘회원을 찾을 수 없어요.’를 보인다.
- 아래에 ‘정지 이력’ 표를 둔다. 칸은 시작 시각, 끝나는 시각, 정지 사유, 처리한 관리자 ID, 해제 시각, 해제 사유, 해제한 관리자 ID다. 해제하지 않았으면 해제 칸은 ‘—’다. 이력이 없으면 ‘정지 이력이 없어요.’다.
- 저장 중에는 버튼과 입력을 막고, 다른 회원을 찾으면 늦게 온 응답은 버린다.
- 데모 `/admin-preview?view=members`도 같은 영역을 예시 데이터로 보여 주고 업무 API는 부르지 않는다.
- 정지 중인 회원을 찾으면 기본 정보의 ‘계정 상태’(정상·탈퇴 처리 중) 옆에 ‘정지 중’ 표시만 붙인다. 끝나는 시각과 사유는 아래 이용 정지 영역에서 본다. R4의 `active`로 정하고, 정지·해제하면 함께 바뀐다. R4를 읽는 동안에는 표시하지 않는다. 계정 상태 값 자체는 바꾸지 않는다.
- 회원 목록(#748-R5)에는 정지 표시를 두지 않는다. 목록 API가 정지 정보를 주지 않기 때문이다.

### #1017-R6 정지된 회원 화면

- 커뮤니티 글·댓글 편집기, 좋아요 버튼, 신고 창은 `MEMBER_SUSPENDED`를 받으면 서버 문구를 그대로 보인다. 쓰던 글·댓글 입력은 지우지 않는다.
- 지금 화면이 서버 문구를 보이는지 구현 PR에서 확인하고, 문구가 가려지는 곳만 고친다. 고칠 곳이 커뮤니티·신고 화면이면 그 담당 리뷰를 받는다.
- 화면 위에 떠 있는 배너나 앱을 열 때의 안내 창은 두지 않는다. 회원에게 알리는 것은 R7의 메일과 마이페이지 표시이고, 쓰려고 할 때는 위 거절 안내가 보인다. (PR #1018 리뷰)

### #1017-R7 정지된 회원에게 알리기

- 정지를 저장한 뒤 가입 이메일로 메일을 한 통 보낸다. 내용은 정지 사유, 끝나는 시각(한국 시간), 막히는 기능(글·댓글 쓰기와 고치기, 좋아요, 신고)과 계속 되는 기능(로그인, 읽기, 자기 기록, 문의하기), 이의 신청 경로(앱의 문의하기, 문의 이메일)다. 이용약관 제12조 ②의 ‘이유와 기간을 알린다’를 이 메일로 채운다. 쓰기를 시도하지 않는 회원과 반려동물이 없어 커뮤니티에서 `PET_REQUIRED`가 먼저 보이는 회원도 이 메일로 안다.
- 메일은 정지를 커밋한 뒤 보낸다. 처음 보내기와 아래 다시 보내기는 같은 발송 절차를 쓴다. (PR #1018 리뷰)
  - 발송 절차: 두 트랜잭션으로 한다. 시각은 둘 다 정지 행 잠금을 얻은 뒤에 읽는다. (고침 #1035: PR #1040 리뷰)
    1. 시도 남기기: 정지 행을 잠그고(`SELECT … FOR UPDATE`) 지금 정지이고 아직 보내지 않았을 때만 `notice_attempted_at`에 시각을 남기고 커밋한다. 이미 보냈거나 지금 정지가 아니면 보내지 않는다. 지난 시도의 결과가 없으면(아래 ‘결과를 모름’) 관리자가 확인한 다시 보내기일 때만 넘어간다. 새 시도를 남길 때 지난 시도의 `notice_failed_at`을 지운다. 결과 시각은 언제나 마지막 시도의 결과이고 시각끼리 비교하지 않으므로, 서버 사이 시계가 어긋나도 지난 실패가 새 시도를 실패로 정하지 않는다. (고침 #1035: PR #1040 재리뷰) 시도를 남기는 저장·커밋이 실패하면 메일을 보내지 않고 보내지 못한 것으로 끝낸다. 정지는 그대로 201 `mailSent: false`이고, 다시 보내기는 200 `mailSent: false`다. 남은 시도가 없으므로 다음 다시 보내기는 확인 없이 보낸다. (고침 #1035: PR #1040 리뷰)
    2. 보내기: 정지 행을 다시 잠그고, 1에서 남긴 시도가 그대로일 때 메일을 보낸다. 메일 서버가 받으면 `notice_sent_at`, 받지 않은 것을 확인하면(연결하지 못함, 거절 응답, 로그인 실패) `notice_failed_at`에 시각을 남기고 커밋해 잠금을 푼다. 받았는지 모르는 오류(응답을 읽다 끊김 등, RFC 5321 §4.5.3.2.6)면 결과 시각을 남기지 않는다. (고침 #1035: PR #1040 재리뷰)
  - 결과를 모름: 메일은 갔는데 2의 저장·커밋이 실패하거나, 메일 서버가 받았는지 모르는 오류가 나면 (고침 #1035: PR #1040 재리뷰) 1의 시도 시각만 남는다. 이 상태를 확인된 실패와 구분해, 다시 보내기가 회원에게 같은 메일을 몰래 한 번 더 보내지 않게 한다. 정지 응답은 `mailSent: false`다.
  - 그래서 처음 발송이 메일 서버에 가 있는 동안 다른 관리자가 다시 보내기를 눌러도, 그 요청은 잠금을 기다렸다가 `notice_sent_at`을 보고 409 ‘이미 안내 메일을 보냈어요.’가 된다. 처음 발송이 실패했다면 그 뒤에 다시 보내기가 보낸다. 어느 순서든 메일은 한 통이다.
  - 메일 서버를 기다리는 동안 이 정지 행만 잠긴다. 다른 회원의 정지와 쓰기 확인(`CheckMemberSuspensionUseCase`, 잠그지 않고 읽음)은 기다리지 않는다. 메일 연결·읽기 시간 제한은 기존 메일 설정을 따른다.
- 보내지 못하면 정지는 되돌리지 않고, 정지 응답 `mailSent: false`로 알린다. `mailSent`는 발송 절차가 끝난 뒤의 `notice_sent_at`으로 정하므로, 다른 관리자의 다시 보내기가 먼저 보냈어도 true다. 해제할 때는 메일을 보내지 않는다.
- 보내지 못한 메일은 관리자가 다시 보낸다. 관리자 회원 조회는 가입 이메일을 보여 주지 않으므로(#645-R2) 주소를 화면에 꺼내지 않고 member가 보낸다. (PR #1018 리뷰)
  - `POST /api/v1/admin/members/suspensions/notice`는 `{"memberId": "101", "suspensionId": "5"}`를 받아, 위 발송 절차로 가입 이메일에 같은 메일을 보낸다. 성공하면 200 `{"mailSent": true, "noticeSentAt": "…"}`, 메일 서버가 받지 않은 것을 확인하면 200 `{"mailSent": false, "noticeSentAt": null}`이다. 이번 시도의 결과를 모르게 되면 아래 409 `SUSPENSION_NOTICE_IN_DOUBT`다. (고침 #1035: PR #1040 재리뷰)
  - 지금 정지가 아니면(해제됨, 기간 끝남, 다른 정지) 409 ‘이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.’, 이미 보냈으면 409 ‘이미 안내 메일을 보냈어요.’다.
  - 지난 시도의 결과를 모르면 보내지 않고 409 `SUSPENSION_NOTICE_IN_DOUBT`, ‘안내 메일이 갔는지 확인하지 못했어요. 회원이 이미 받았을 수 있어요. 그래도 보내려면 한 번 더 확인해 주세요.’다. 관리자 화면은 이 문구를 확인 창으로 보이고, 관리자가 고르면 `"resendInDoubt": true`를 더해 다시 부른다. 이때만 보내며 회원이 같은 메일을 두 통 받을 수 있다. 다른 409는 `CONFLICT`다. (고침 #1035: PR #1040 리뷰) 두 관리자가 함께 누르거나 처음 발송 중에 눌러도 같은 잠금 때문에 메일은 한 통이다.
  - 관리자 화면은 정지 직후 `mailSent: false`이면 ‘안내 메일을 보내지 못했어요. 메일 다시 보내기를 눌러 주세요.’를 보이고, 이용 정지 영역의 메일 상태(R5)에 ‘메일 다시 보내기’를 둔다.
  - 다시 보내도 계속 실패하면 메일 서버 문제다. 담당자는 서버 `.env`의 메일 설정(`SPRING_MAIL_*`)과 백엔드 로그를 확인해 고친 뒤 다시 보낸다. 그동안 회원은 쓰려고 할 때 거절 안내(R3)와, 로그인하면 마이페이지 카드로 사유와 기간을 본다.
- 메일은 member가 비밀번호 변경 메일(`SendPasswordChangeMailPort`)과 같은 방식으로 새 out 포트(`SendSuspensionMailPort`)와 SMTP 어댑터로 보낸다. 받는 주소는 회원의 가입 이메일이다.
- 회원 정보 `GET /api/v1/members/me` 응답에 `suspension`(지금 정지면 `{endsAt, reason}`, 아니면 null)을 더한다. 같은 회원 응답을 쓰는 로그인·가입·닉네임 변경 응답에도 같은 값이 들어간다. (고침 #1035: 회원 응답을 한 곳에서 만들어 응답마다 값이 달라지지 않게 함) 마이페이지는 이 값이 있으면 ‘이용 제한 중’ 카드에 사유, 끝나는 시각(한국 시간), 막히는 기능, ‘문의하기로 이의 신청’ 링크와 문의 이메일을 보인다. 기간이 지나거나 해제되면 다음 조회부터 카드가 사라진다.
- 탈퇴 처리 중인 회원은 메일만 받는다(로그인하지 않으므로 마이페이지를 보지 않는다). 메일을 보내지 못하면 위의 다시 보내기로 보낸다. 다시 보내기 전에 복구하면 로그인 뒤 마이페이지 카드로 본다.

## 화면과 데이터 흐름

| 위치 | 하는 일 |
| --- | --- |
| member | 새 테이블 `member_suspension`과 도메인. 입력 포트 `SuspendMemberUseCase`(스위치 확인 → 회원 행 잠금(`LoadMemberPort.loadForSuspension`) → 지금 정지 확인 → 저장 → 커밋 뒤 메일), `LiftMemberSuspensionUseCase`, `ListMemberSuspensionsUseCase`, `CheckMemberSuspensionUseCase`(지금 정지 또는 없음), `ResendSuspensionNoticeUseCase`. 처음 보내기와 다시 보내기는 같은 발송 절차(정지 행 잠금 → 지금 정지·미발송 확인 → `notice_attempted_at` 커밋 → 정지 행 잠금 → 메일 → `notice_sent_at` 또는 `notice_failed_at`, 받았는지 모르면 남기지 않음 (고침 #1035: PR #1040 재리뷰))를 쓴다. 메일은 새 out 포트 `SendSuspensionMailPort`와 `adapter/out/mail/` 어댑터. 정지 스위치는 새 out 포트 `CheckMemberSuspensionSwitchPort`와 `adapter/out/config/` 어댑터로 읽는다(서비스는 설정을 직접 읽지 않는다, #674). 회원 응답에 `suspension`. 하드 삭제 때 회원의 정지 행을 먼저 지운다 (고침 #1035: 회원 행 잠금 조회와 스위치 포트를 이름으로 적음) |
| admin 백엔드 | `AdminMemberController`에 네 API(정지, 해제, 이력, 메일 다시 보내기)를 더한다. 서비스가 `CheckAdminAccessPort`로 관리자를 확인하고, `adapter/out/member/` 어댑터가 member 입력 포트를 부른다. 회원 찾기는 기본 조회와 같은 대상 기준을 쓴다 |
| community | `CommunityAccess`에 쓰기 확인을 더해 글·댓글 쓰기·고치기와 좋아요 누르기 서비스가 부른다. 새 out 포트의 어댑터가 member의 `CheckMemberSuspensionUseCase`를 부른다. 좋아요 취소는 지금처럼 반려동물 확인만 한다 |
| report | `CreateReportService`가 새 out 포트로 같은 확인을 한다 |
| 공통 | `ErrorCode`에 `MEMBER_SUSPENDED`(403)를 더한다. 정지 예외(`MemberSuspendedException`, 끝나는 시각·사유)는 member에 두고 `CheckMemberSuspensionUseCase.requireNotSuspended`가 던진다. 문구는 문의 이메일 설정을 아는 `MemberExceptionHandler`가 만든다. 위치정보 동의 확인(`LocationConsentRequiredException`)과 같은 방식이라, community·report 어댑터는 member 입력 포트를 부르기만 한다 (고침 #1036: 구현 PR에서 정함) |
| admin 프론트 | `adminMemberApi.ts`에 네 요청, 새 `AdminMemberSuspension` 영역을 `AdminMemberExtras` 아래에 두고, 기본 정보의 계정 상태 옆 ‘정지 중’ 표시를 그 상태로 그린다. 데모 출처도 같은 모양 |
| 커뮤니티·신고 프론트 | R6대로 서버 문구가 보이는지 확인한다 |
| 마이페이지 프론트 | 회원 정보의 `suspension`으로 ‘이용 제한 중’ 카드를 그린다(R7) |

```json
{
  "active": { "suspensionId": "5", "startsAt": "2026-12-09T05:00:00Z", "endsAt": "2026-12-16T05:00:00Z",
    "reason": "광고 글 반복 게시", "suspendedBy": "1", "liftedAt": null, "liftedBy": null, "liftReason": null },
  "items": [
    { "suspensionId": "5", "startsAt": "2026-12-09T05:00:00Z", "endsAt": "2026-12-16T05:00:00Z",
      "reason": "광고 글 반복 게시", "suspendedBy": "1", "liftedAt": null, "liftedBy": null, "liftReason": null },
    { "suspensionId": "2", "startsAt": "2026-11-01T05:00:00Z", "endsAt": "2026-11-04T05:00:00Z",
      "reason": "욕설", "suspendedBy": "1", "liftedAt": "2026-11-02T01:00:00Z", "liftedBy": "7",
      "liftReason": "오신고 확인" }
  ]
}
```

## 데이터

`member_suspension` (member 소유). 다른 도메인은 이 테이블을 읽지 않고 member 입력 포트로만 묻는다.

| 열 | 내용 |
| --- | --- |
| `id` | 정지 ID |
| `member_id` | 정지된 회원. `member`에 외래 키, 하드 삭제 때 먼저 지운다 |
| `starts_at`, `ends_at` | 시작·끝나는 시각 |
| `reason` | 회원에게 보이는 사유(500자) |
| `suspended_by` | 정지한 관리자 회원 ID. 외래 키는 걸지 않는다(관리자가 탈퇴해도 이력은 남긴다) |
| `lifted_at`, `lifted_by`, `lift_reason` | 해제 시각·관리자·사유(500자, 관리자만 봄). 해제하지 않았으면 셋 다 null |
| `notice_attempted_at` | 마지막으로 정지 안내 메일을 보내려 한 시각. 메일을 보내기 전에 커밋한다. 아직이면 null (R7, 고침 #1035: PR #1040 리뷰) |
| `notice_sent_at` | 정지 안내 메일을 보낸 시각. 아직이면 null (R7) |
| `notice_failed_at` | 마지막 시도를 메일 서버가 받지 않은 것을 확인한 시각. 없으면 null. 새 시도를 남길 때 지운다 (R7, 고침 #1035: PR #1040 재리뷰) |
| `created_at` | 저장 시각 |

- 지금 정지는 `lifted_at IS NULL AND ends_at > now`다. 한 회원에 지금 정지는 하나다. R1이 회원 행 잠금으로 지킨다.
- 인덱스: `(member_id, id DESC)`.
- 스키마는 다른 테이블처럼 배포용 `db/member-suspension-schema.sql`을 함께 둔다.

## 시나리오

### #1017-S1 관리자가 회원을 정지한다 [테스트·직접]

- Given 관리자 X가 회원 A(101)를 회원 조회에서 찾았다. A는 정지 이력이 없다.
- When X가 7일과 사유 `  광고 글 반복 게시  `로 정지한다.
- Then `POST /admin/members/suspensions`가 `{"memberId":"101","days":7,"reason":"  광고 글 반복 게시  "}`로 나가고 201이다. 서버는 사유를 `광고 글 반복 게시`로 저장하고 끝나는 시각은 시작 + 7일이다. 화면은 ‘정지 중’, 끝나는 시각, 사유, X의 ID와 ‘정지 해제’를 보이고, 기본 정보의 계정 상태 옆에 ‘정지 중’이 붙으며 이력 표에 한 줄이 생긴다.
- When X가 A를 다시 정지하려 한다(다른 탭에서).
- Then 409 ‘이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요.’이고 정지는 하나다.
- When 같은 회원에 두 정지 요청을 동시에 보낸다.
- Then 하나는 201, 하나는 409다.
- When 관리자 계정 Y나 X 자신을 정지하려 한다.
- Then 409 ‘관리자 계정은 정지할 수 없어요.’다.

### #1017-S2 정지 중 쓰기는 막힌다 [테스트·직접]

- Given A가 정지 중이고 반려동물이 있다. A의 글 P와 댓글 C, 다른 회원의 글 Q가 있다.
- When A가 글 쓰기, P 고치기, Q에 댓글 쓰기, C 고치기, Q에 좋아요, Q 신고를 한다.
- Then 모두 403 `MEMBER_SUSPENDED`이고 문구에 끝나는 시각(한국 시간)과 사유가 있다. 글·댓글·좋아요·신고가 생기거나 바뀌지 않는다.
- When 커뮤니티 편집기에서 글을 저장한다.
- Then 편집기에 그 문구가 보이고 쓰던 제목과 본문이 남는다.
- Given 반려동물이 없는 정지 회원이다.
- Then 글 쓰기는 지금처럼 403 `PET_REQUIRED`다.

### #1017-S3 정지 중에도 되는 것 [테스트]

- Given A가 정지 중이다.
- When A가 로그인하고, 커뮤니티 목록·상세를 읽고, P와 C를 지우고, 전에 누른 좋아요를 취소하고, 북마크하고, 일기를 쓰고, 문의를 보낸다.
- Then 모두 지금처럼 성공한다.

### #1017-S4 기간이 지나면 풀린다 [테스트]

- Given A의 정지 끝나는 시각이 지났다(테스트는 시계를 옮긴다).
- When A가 글을 쓴다.
- Then 성공한다. 정지 행은 바뀌지 않았고 R4의 `active`는 null이다.

### #1017-S5 관리자가 해제한다 [테스트·직접]

- Given A가 정지 중이고 관리자 X와 Z가 같은 정지(5)를 보고 있다.
- When X가 해제 사유를 비우고 ‘정지 해제’를 누른다.
- Then 요청 없이 ‘해제 사유는 1~500자로 입력해 주세요.’다.
- When X가 해제 사유 ‘오신고 확인’을 적고 ‘정지 해제’를 누른다.
- Then `{"memberId":"101","suspensionId":"5","reason":"오신고 확인"}`로 나가 200이고, 화면은 정지 입력으로 바뀌고 기본 정보의 ‘정지 중’ 표시가 사라지며 이력의 5에 해제 시각·사유·관리자가 보인다. A는 바로 글을 쓸 수 있다.
- When Z가 해제 사유를 적고 이어서 ‘정지 해제’를 누른다.
- Then 409 ‘이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.’가 보이고 상태를 다시 읽어 정지 입력이 보인다.

### #1017-S6 정지 상태와 이력 [테스트·직접]

- Given A에게 해제된 정지 2, 기간이 끝난 정지 3, 지금 정지 5가 있다. B는 이력이 없다.
- When 관리자가 A와 B의 이력을 읽는다.
- Then A는 `active`가 5이고 `items`가 5·3·2 순서다. 2만 `liftedAt`·`liftReason`이 있다. B는 `{"active": null, "items": []}`다.
- When 관리자가 화면에서 A와 B를 찾는다.
- Then A는 기본 정보의 계정 상태 옆에 ‘정지 중’이 보이고, B는 보이지 않는다.
- Given A가 탈퇴해 30일이 지나 하드 삭제됐다.
- Then A의 정지 행이 모두 지워지고 이력 API는 404다.

### #1017-S7 권한과 입력 오류 [테스트]

- When 비로그인, 일반 회원, 관리자, 역할이 회수된 관리자 세션으로 네 API를 부른다.
- Then 401, 403, 성공, 403이다.
- When `{"memberId": 101, ...}`, `{"memberId": "0101", ...}`, `days` 0·366·`"7"`, 빈 사유·공백 사유·501자 사유, 깨진 JSON으로 정지한다. 해제도 사유 없이, 공백 사유, 501자 사유로 부른다.
- Then 모두 400 `VALIDATION`이다. `Content-Type: text/plain`은 415다. 없는 회원은 404다.

### #1017-S9 정지된 회원에게 알린다 (R7) [테스트·직접]

- Given 반려동물이 없는 회원 A를 관리자가 7일, 사유 ‘광고 글 반복 게시’로 정지한다.
- Then A의 가입 이메일로 메일이 한 통 가고, 본문에 사유, 끝나는 시각(한국 시간), 막히는 기능, 문의하기와 문의 이메일이 있다. 응답의 `mailSent`는 true다.
- When A가 로그인해 마이페이지를 연다.
- Then ‘이용 제한 중’ 카드에 같은 사유와 끝나는 시각, ‘문의하기로 이의 신청’ 링크와 문의 이메일이 보인다. `GET /members/me`의 `suspension`은 `{endsAt, reason}`이다.
- Given 메일 발송이 실패한다.
- Then 정지는 저장되고 201이며 `mailSent`는 false다. 관리자 화면에 ‘안내 메일을 보내지 못했어요. 메일 다시 보내기를 눌러 주세요.’와 ‘메일 다시 보내기’가 보이고, 회원 이메일 주소는 화면과 응답 어디에도 없다. 이력의 `noticeSentAt`은 null이다.
- When 메일 서버가 돌아온 뒤 관리자가 ‘메일 다시 보내기’를 누른다.
- Then `POST /admin/members/suspensions/notice`가 `{"memberId":"101","suspensionId":"5"}`로 나가 200 `mailSent: true`이고, A의 가입 이메일로 같은 메일이 한 통 간다. 화면은 ‘안내 메일 보냄 · 시각’으로 바뀐다.
- When 다른 관리자가 이어서 ‘메일 다시 보내기’를 누르거나, 두 관리자가 동시에 누른다.
- Then 메일은 한 통만 가고, 늦은 요청은 409 ‘이미 안내 메일을 보냈어요.’다. 해제한 정지에 다시 보내기를 부르면 409 ‘이미 끝났거나 바뀐 정지예요. 다시 불러와 주세요.’다.
- Given 관리자 X가 회원 C를 정지했고, 처음 메일이 메일 서버 응답을 기다리고 있다(테스트는 메일 어댑터를 멈춰 둔다). 관리자 Z의 화면은 C의 이력을 읽어 ‘안내 메일 보내는 중’과 ‘메일 다시 보내기’를 보인다.
- When Z가 그 사이에 ‘메일 다시 보내기’를 누른다.
- Then Z의 요청은 처음 발송이 끝날 때까지 기다린다. 처음 발송이 성공하면 Z는 409 ‘이미 안내 메일을 보냈어요.’이고, 실패하면 Z의 요청이 보낸다. 두 경우 모두 C에게 메일은 한 통이고, 메일 어댑터 호출도 성공한 것은 한 번이다. (PR #1018 리뷰)
- Given 탈퇴 처리 중인 회원 B를 정지했는데 메일이 실패했다.
- When 메일 서버가 돌아온 뒤 다시 보내기를 누른다.
- Then B의 가입 이메일로 메일이 간다. (PR #1018 리뷰)
- Given 회원 D를 정지할 때 메일은 갔는데 발송 시각 저장이 실패했다(테스트는 저장을 한 번 실패시킨다).
- Then 정지는 저장되고 201이며 `mailSent`는 false다. 이력의 `noticeAttemptedAt`만 있고 `noticeSentAt`·`noticeFailedAt`은 null이다.
- When 관리자가 ‘메일 다시 보내기’를 누른다.
- Then 409 `SUSPENSION_NOTICE_IN_DOUBT`이고 메일은 가지 않는다. 관리자가 확인 창에서 보내기를 고르면 `resendInDoubt: true`로 200 `mailSent: true`이고 메일이 한 통 더 간다. 그 뒤 다시 보내기는 409 ‘이미 안내 메일을 보냈어요.’다. (고침 #1035: PR #1040 리뷰)
- Given 회원 E의 첫 메일이 메일 서버에 연결하지 못해 실패했다. 다시 보내기는 시계가 그 실패 시각보다 1초 늦은 서버가 받고, 메일은 갔는데 발송 시각 저장이 실패한다.
- Then 다시 보내기는 409 `SUSPENSION_NOTICE_IN_DOUBT`이다. 이력의 `noticeFailedAt`은 null이고, 그 뒤 확인 없는 다시 보내기도 409이며 메일은 한 통이다. (고침 #1035: PR #1040 재리뷰)
- Given 메일 서버가 응답을 읽다 끊긴다(받았는지 모름). 또는 연결하지 못하거나 거절 응답을 보낸다(받지 않음).
- Then 정지는 201이고 `mailSent`는 false다. 받았는지 모르면 `noticeFailedAt`이 null이고 다시 보내기는 409 `SUSPENSION_NOTICE_IN_DOUBT`이며 메일은 가지 않는다. 받지 않았으면 `noticeFailedAt`이 있고 다시 보내기가 200 `mailSent: true`로 보낸다. (고침 #1035: PR #1040 재리뷰)
- When 관리자가 정지를 해제하거나 기간이 지난다.
- Then 메일은 가지 않고, 마이페이지의 카드가 사라지며 `suspension`은 null이다.

### #1017-S10 정지 스위치가 꺼져 있으면 접수하지 않는다 (R1) [테스트·직접]

- Given 서버 스위치 `PAWMENTO_MEMBER_SUSPENSION_ENABLED`가 꺼져 있다(기본).
- When 관리자가 회원 A를 정지한다.
- Then 409 ‘이용 정지는 아직 쓸 수 없어요.’이고 정지 행과 메일이 생기지 않는다. A의 쓰기는 그대로 된다. 해제·조회 API는 지금처럼 응답한다.
- Given 스위치를 켠 배포 환경이다(작업 순서 4).
- When 시험 계정을 정지한다.
- Then 그 계정의 글 쓰기·신고가 403 `MEMBER_SUSPENDED`이고, 메일이 오며, 마이페이지에 카드가 보인다. 확인한 뒤 해제한다.

### #1017-S8 화면 오류와 데모 [테스트·직접]

- Given 실제 `/admin/members`에서 A를 찾았다.
- When 사유를 비우고 ‘정지’를 누른다.
- Then 요청 없이 ‘정지 사유는 1~500자로 입력해 주세요.’다.
- Given 정지 요청이 503, 401, 403을 반환한다.
- Then 503은 일시 오류 안내와 입력 유지, 401·403은 회원 결과를 비우고 로그인·권한 안내다.
- When A의 정지 응답이 늦는 사이 B를 찾는다.
- Then 늦은 응답은 B의 화면을 바꾸지 않는다.
- Given 데모 `/admin-preview?view=members`다.
- Then 예시 회원을 정지·해제할 수 있고 업무 API 요청은 0건이다.

## 범위 밖

- 경고, 영구 정지, 이용계약 해지(강제 탈퇴), 로그인 차단.
- 신고 처리 화면(#746)에서 바로 정지하기. 신고 상세의 ‘회원 보기’로 회원 조회에 가서 정지한다.
- 해제 알림 메일, 푸시 알림, 화면 위에 떠 있는 정지 배너. 정지 알림은 정지할 때의 메일과 마이페이지 카드(R7)로 한다.
- 정지 기간 고치기. 해제하고 새로 정지한다.
- 50건을 넘는 이력 페이지.
- 회원 목록(#748)에서 정지 회원 거르기·표시.
- 닉네임 바꾸기 막기.

## 작업 순서

1. member에 정지 테이블·도메인·입력 포트, 정지 메일, 회원 정보의 `suspension`, 하드 삭제 정리를 더하고, admin에 네 API와 정지 스위치(기본 꺼짐)를 더한다 — S1, S4(조회 부분), S5, S6, S7, S9(서버), S10(꺼짐)
   - 파일: `member/domain/MemberSuspension.java`, `member/application/port/in/`의 다섯 유스케이스와 명령·결과, `member/application/service/`, `member/adapter/out/persistence/`의 엔티티·저장소·어댑터, `member/application/port/out/SendSuspensionMailPort.java`와 `member/adapter/out/mail/` 어댑터, `member/application/port/out/CheckMemberSuspensionSwitchPort.java`와 `member/adapter/out/config/` 어댑터, `LoadMemberPort.loadForSuspension`(회원 행 잠금), 회원 응답(`MemberResponse`·`MemberResponses`), `MemberHardDeleteAdapter.java`(한 줄), `db/member-suspension-schema.sql`, `application.yml`·`compose.yaml`(스위치 한 줄씩, 기본 `false`), `admin/adapter/in/web/AdminMemberController.java`와 요청·응답, `admin/application/` 유스케이스·서비스, `admin/application/port/out/`, `admin/adapter/out/member/`
   - 확인: `./gradlew test --tests '*MemberSuspension*' --tests '*AdminMember*' --tests '*HardDelete*' --tests '*HexagonalArchitectureTest'`. 정지 테스트는 스위치를 켠 설정으로 돌리고, 꺼진 설정에서 409와 정지·메일 없음도 확인한다
   - 리뷰: member 변경은 member 담당
2. community·report에 정지 확인을 더한다 — S2, S3, S4
   - 선행: 1
   - 파일: `global/error/ErrorCode.java`(`MEMBER_SUSPENDED`), `community/application/service/CommunityAccess.java`와 쓰기 서비스 다섯 곳, `community/application/port/out/`·`community/adapter/out/member/`, `report/application/service/CreateReportService.java`, `report/application/port/out/`·`report/adapter/out/member/`
   - 확인: `./gradlew test --tests 'com.pawmento.community.*' --tests 'com.pawmento.report.*' --tests '*MemberSuspension*'`
   - 리뷰: community 담당. report는 admin 담당 범위라 따로 받지 않는다. member 입력 포트에 `requireNotSuspended`를 더하므로 member 담당 리뷰도 받는다 (고침 #1036)
3. 관리자 화면에 이용 정지 영역을 붙이고 데모를 같은 화면으로 둔다. 마이페이지에 ‘이용 제한 중’ 카드를 둔다. 커뮤니티·신고 화면이 서버 문구를 보이는지 확인한다 — S1, S5, S6, S8, S9(화면), S2(화면)
   - 선행: 1(실제 연결 확인은 1·2 머지 뒤)
   - 파일: `features/admin/api/adminMemberApi.ts`·`adminMemberSource.ts`, `features/admin/types/adminMember.ts`, `features/admin/utils/memberSuspensionState.ts`, `features/admin/utils/adminPreviewData.ts`, `features/admin/components/AdminMemberSuspension.tsx`·`AdminMemberScreen.tsx`·`AdminMemberPreview.tsx`, `tests/admin-member-suspension.test.ts`
   - 확인: `node --experimental-strip-types --test tests/admin-member-suspension.test.ts tests/admin-member.test.ts tests/dependency-boundaries.test.ts`, `npx tsc --noEmit`, `npm run lint`
4. 정지 열기: 1·2·3이 같은 배포 환경에 올라간 것을 확인한 뒤 서버 `.env`에 `PAWMENTO_MEMBER_SUSPENSION_ENABLED=true`를 넣고 다시 띄운다. 켠 뒤 시험 계정으로 S10의 [직접] 확인(정지 → 글 쓰기·신고 403, 메일 도착, 마이페이지 카드 → 해제)을 하고, 결과를 3단계 PR이나 이슈에 남긴다. 2가 배포되기 전에는 켜지 않는다. (PR #1018 리뷰)
   - 선행: 1, 2, 3

PR을 세 번 올리므로 서브 이슈로 나눈다. 4는 코드 변경 없이 배포 설정과 확인만 한다.

## 정한 것

- 제재는 기간 정지만 둔다. 경고·영구 정지·해지는 두지 않는다. (12/9 결정)
- 정지는 로그인을 막지 않고 남에게 보이는 쓰기만 막는다. 정지 중에도 자기 반려동물 기록을 보고 쓸 수 있어야 하기 때문이다. (12/9 결정)
- 관리자는 회원 조회 화면에서 바로 정지·해제한다. 회원 조회는 읽기 전용이 아니게 된다. (12/9 결정)
- 정지 중인 회원은 관리자 회원 조회의 기본 정보에 ‘정지 중’으로 표시한다. 회원 화면에는 떠 있는 배너를 두지 않는다. (12/9 결정)
- 정지 사유·기간·이의 신청 경로는 정지할 때 메일로 알리고, 마이페이지에 ‘이용 제한 중’ 카드로 보인다. 쓰기 거절 안내만으로는 쓰기를 시도하지 않거나 반려동물이 없는 회원이 알 수 없기 때문이다. (12/9 결정, PR #1018 리뷰)
- 정지 API는 서버 스위치(기본 꺼짐) 뒤에 두고, 쓰기 제한이 배포된 것을 확인한 뒤 켠다. (PR #1018 리뷰)
- 정지 메일을 보내지 못하면 자동으로 다시 시도하지 않고, 관리자가 ‘메일 다시 보내기’로 member에 다시 보내게 한다. 회원 이메일 주소는 관리자 화면에 꺼내지 않는다. 실패는 대개 메일 서버 설정 문제라 담당자가 고친 뒤 보내는 편이 같은 실패를 되풀이하지 않는다. (PR #1018 리뷰)
- 해제할 때도 사유를 받는다. 해제 사유는 관리자만 본다. (12/9 결정)
- member 변경도 admin 담당이 만들고 member 담당 리뷰를 받는다. #956의 위치 철회 처리와 같은 방식이다. (12/9 결정)
- 기간이 끝났을 때 상태를 바꾸는 스케줄러를 두지 않는다. 지금 정지는 끝나는 시각과 지금 시각을 비교해 정한다.
- 정지 사유는 회원에게 그대로 보인다. 약관 제12조 ②의 ‘이유와 기간을 알린다’는 정지 메일과 마이페이지 카드로 채운다. 이의 신청은 문의하기와 문의 이메일 둘 다로 받는다. 문의하기는 정지 중에도 쓸 수 있고, 앱에 들어오지 않는 회원은 메일로 신청할 수 있다. 정지할 때 관리자만 보는 메모는 따로 두지 않는다. (12/9 결정, PR #1018 리뷰)
- 회원 식별자는 네 API 모두 주소가 아니라 본문으로 받는다(#665와 같음).
- 정지된 회원의 글·댓글 쓰기·고치기와 좋아요를 막는 확인을 admin 담당이 커뮤니티 코드(`CommunityAccess` 뒤, 새 out 포트와 member 어댑터)에 만든다. 커뮤니티 담당이 확인했고(12/9, 구두), 구현 PR에서 커뮤니티 변경을 리뷰받는다. 신고(report)는 admin 담당 범위다. (고침 #1036)

## 확인할 것

- **member 담당**: 정지 테이블과 다섯 입력 포트를 member에 두는 것, 회원 행 잠금(`LoadMemberPort.loadForSuspension`)으로 지금 정지를 하나로 지키는 것, 정지 스위치 out 포트, 하드 삭제 어댑터에 한 줄 더하는 것. 탈퇴 처리 중 회원을 정지할 수 있게 둔 것(R1). 정지 메일 out 포트·SMTP 어댑터, 보내지 못한 메일을 member가 다시 보내는 것(정지 행 잠금으로 한 통만), 회원 응답(`GET /members/me`와 로그인·가입·닉네임 변경)의 `suspension`(R7).
- **약관 담당**: 이용약관 제12조 ②의 ‘알림’을 정지 메일과 마이페이지 카드로 채우는 것. 게시된 제12조 ②의 이의 신청 경로 ‘문의 이메일’을 ‘앱의 문의하기 또는 문의 이메일’로 고치는 것(R3·R7 안내와 맞춤, PR #1018 리뷰). 제12조 ① 확인할 것 5번(정지 기능이 생기면 맞춘다)을 이 이슈 머지 때 고치는 것.

## 참고

- [이용약관 제12조와 확인할 것 5번](../legal/service-terms.md) · [커뮤니티 접근 제한 #790](../community/access.md) · [회원 탈퇴와 하드 삭제](../member/withdrawal.md)
