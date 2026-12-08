# 신고 처리용 글 숨김과 글 상태 버전

관련 이슈: [#864](https://github.com/likelion-backendschool-9th/pawmento/issues/864) ([#92](https://github.com/likelion-backendschool-9th/pawmento/issues/92)의 서브 이슈). 요청한 포트의 계약은 [관리자 신고 관리 계획](../admin/report-management.md#community에-요청하는-입력-포트)의 ①·②와 Q3·Q5, #92-S8·S9다. 숨긴 글의 동작은 [community README](README.md#정한-것)와 [report README](../report/README.md#정한-것)의 정한 것을 따른다.

## 한눈에
- 끝나면: report가 글 상태와 함께 글 `version`을 읽는다. 관리자가 신고를 처리하면 report가 숨김 입력 포트를 불러 공개 글을 숨긴다. 숨긴 글은 작성자 말고는 볼 수 없고, 작성자도 화면에서 제목과 안내, 삭제 버튼만 본다. 댓글·첨부·작성자별 목록도 숨긴 글을 막는다.
- 결정 필요: 없음. 프론트엔드도 이 이슈에서 한다(`정한 것`).
- 규모: PR 5개(1, 2a, 2b, 3, 4단계). 1단계(상태에 버전)를 먼저 올려 관리자 상세 PR을 바로 시작하게 한다. 숨김 입력 포트는 숨긴 글을 막는 백엔드와 그 글을 그리는 프론트엔드가 들어간 뒤 마지막에 올린다.

## 1. 글 상태에 버전 (#864-R1)
`ListPostStatesUseCase`의 결과(`PostStateResult`)가 글의 현재 `version`을 함께 준다. 관리자 상세의 `targetVersion`이 이 값이다.

#864-S1 정상 [테스트]
- Given 공개 글 7은 version 3이다
- Given 글 8은 version 1에서 작성자가 지워 version 2다
- When  report가 `ListPostStatesUseCase.list({7, 8, 999})`를 부른다
- Then  글 7은 `VISIBLE`·version 3이다
- Then  글 8은 `DELETED`·version 2다
- Then  행이 없는 999는 결과에 없다

## 2. 신고 처리용 숨김 입력 포트 (#864-R2)
report가 자기 트랜잭션 안에서 `HidePostForReportUseCase.hide(postId, expectedVersion)`를 부르면, 공개 글이고 버전이 같을 때만 숨긴다. 반환값은 없다.

#864-S2 정상 [테스트]
- Given 공개 글 7은 version 3이다
- When  report 트랜잭션에서 `hide(7, 3)`을 부르고 커밋한다
- Then  새 트랜잭션에서 읽은 글 7은 숨김 시각이 있고 version 4다
- Then  상태 조회는 글 7을 `HIDDEN`·version 4로 준다
- Then  제목과 본문은 숨기기 전 그대로다

#864-S3 경계: 바꾸지 않는 글 [테스트]
- Given 숨긴 글 7(version 4), 지운 글 8(version 2)이 있고 글 999는 없다
- When  `hide(7, 0)`, `hide(8, 0)`, `hide(999, null)`을 부른다
- Then  셋 다 예외 없이 끝난다
- Then  글 7과 8의 숨김 시각·삭제 시각·version은 그대로다
- 기대 버전을 보지 않는다. 버전이 달라도 409가 아니다

#864-S4 실패: 관리자가 본 뒤 고쳐진 글 [테스트]
- Given 공개 글 7은 version 4다(관리자는 version 3을 봤다)
- When  report 트랜잭션에서 `hide(7, 3)`을 부른다
- Then  409 `CONFLICT`로 바뀌는 예외가 올라간다
- Then  그 트랜잭션이 롤백된 뒤 글 7은 공개·version 4다
- `expectedVersion`이 null이어도 같다

#864-S5 실패: 숨김과 작성자 수정의 경합 [테스트]
- Given 공개 글 7은 version 3이다
- Given 작성자 수정 트랜잭션이 글 7(version 3)을 읽고 멈춰 있다
- When  별도 트랜잭션이 `hide(7, 3)`을 불러 커밋한 뒤 멈춘 수정이 이어진다
- Then  수정 요청은 409 `CONFLICT`다
- Then  새 트랜잭션에서 읽은 글 7은 숨김·version 4이고 본문은 숨김 전 그대로다
- 실제 PostgreSQL의 별도 트랜잭션과 latch로 순서를 맞춘다. report의 신고 처리까지 함께 도는 경합은 #92-S8로 처리 PR에서 확인한다

## 3. 상태 판정 순서 (#864-R3)
상태 조회는 삭제 시각이 있으면 `DELETED`, 다음으로 숨김 시각이 있으면 `HIDDEN`, 나머지는 `VISIBLE`을 준다.

#864-S6 정상 [테스트]
- Given 글 7은 숨김 시각이 있고, 글 9는 숨김 시각과 삭제 시각이 모두 있다
- When  report가 `list({7, 9})`를 부른다
- Then  글 7은 `HIDDEN`, 글 9는 `DELETED`다
- Then  관리자 신고 목록의 `targetState`도 글 7의 신고는 `HIDDEN`이다

## 4. 공개 목록과 상세 (#864-R4)
숨긴 글은 카테고리 목록에서 빠지고, 상세는 작성자에게만 제목과 숨김 안내를 준다.

#864-S7 정상 [테스트]
- Given `CARE` 카테고리에 공개 글 6과 숨긴 글 7이 있다. 글 7의 작성자는 A다
- When  다른 회원 B가 `CARE` 목록을 본다
- Then  글 6만 나온다
- When  B가 글 7 상세를 연다
- Then  404다
- When  A가 글 7 상세를 연다
- Then  200과 `hidden: true`, 제목, `hiddenNotice: "운영 정책에 따라 숨겨진 글이에요."`를 받는다
- Then  `body`는 null, `attachments`는 빈 배열, `commentCount`는 null이다
- When  A가 글 6 상세를 연다
- Then  `hidden: false`, `hiddenNotice: null`이고 나머지는 지금과 같다

## 5. 작성자의 수정·삭제와 신고 접수 (#864-R5)
숨긴 글은 작성자가 고칠 수 없고 지울 수는 있다. 숨긴 글은 신고할 수 없다.

#864-S8 정상 [테스트]
- Given 숨긴 글 7의 작성자는 A다
- When  A가 글 7을 고친다
- Then  409 `CONFLICT`이고 글 7은 그대로다
- When  B가 글 7을 고치거나 지운다
- Then  둘 다 403이 아니라 404이고 글 7은 그대로다
- When  B가 글 7을 신고한다
- Then  404다
- When  A가 글 7을 지운다
- Then  204이고, 그 뒤 A의 상세도 404, 상태 조회는 `DELETED`다
- Then  글 7의 신고 기록은 남는다

## 6. 숨긴 글의 댓글과 첨부 (#864-R6)
숨긴 글의 댓글 목록·작성·수정과 첨부 이미지 요청은 모두 404다. 댓글 작성자는 자기 댓글을 지울 수 있다. 글 작성자를 포함한 다른 회원의 댓글 삭제 요청은 404다.

#864-S9 정상 [테스트]
- Given 숨긴 글 7(작성자 A)에 이미지 1장과 B의 댓글 1개가 있다
- When  A와 B가 각각 글 7의 댓글 목록을 본다
- Then  둘 다 404다
- When  A와 B가 각각 글 7에 댓글을 쓴다
- Then  둘 다 404이고 댓글은 생기지 않는다
- When  A와 B가 각각 글 7 첨부의 원본과 썸네일을 연다
- Then  모두 404다

#864-S10 정상: 이미 달린 댓글 [테스트]
- Given S9의 B 댓글이 있다
- When  B가 그 댓글을 고친다
- Then  404이고 댓글은 그대로다
- When  댓글 작성자가 아닌 회원(글 작성자 포함)이 그 댓글의 삭제를 요청한다
- Then  404이고 댓글은 그대로다 (고침 #912: 댓글이 있다는 것을 알리지 않음)
- When  B가 그 댓글을 지운다
- Then  204다

#864-S15 실패: 댓글 수정과 숨김의 경합 [테스트]
- Given 공개 글 7에 B의 댓글 1개가 있다
- Given 글 7을 숨기는 트랜잭션이 커밋 직전에 멈춰 있다
- When  B의 댓글 수정이 시작되고, 숨김이 커밋된다
- Then  댓글 수정은 404이고, 새 트랜잭션에서 읽은 댓글 본문은 수정 전 그대로다
- 댓글 수정은 댓글을 읽기 전에 부모 글 행을 공유 잠금(`FOR SHARE`)으로 읽는다. 댓글 작성(`findVisibleByIdForInteraction`)과 같은 방식이다. 그래서 숨김이 먼저 잡으면 수정이 기다렸다 숨김을 보고, 수정이 먼저 잡으면 숨김이 수정 커밋을 기다린다
- 실제 PostgreSQL의 별도 트랜잭션과 latch로 순서를 맞추고, 숨김은 2b단계에서 `hidden_at`과 `version`을 바꾸는 SQL로 대신한다

## 7. 작성자별 글 목록 (#864-R7)
`GET /posts?authorId=`에서 숨긴 글은 비작성자에게 빠진다. 작성자 본인 목록에는 남되 제목과 숨김 표시만 준다. 게시물 수도 같은 기준으로 센다.

#864-S11 정상: 비작성자 [테스트]
- Given A의 글은 공개 글 2개(이미지 있는 글 1개, 글만 있는 글 1개)와 이미지가 있는 숨긴 글 1개다
- When  B가 `GET /posts?authorId=<A>&size=20`을 부른다
- Then  공개 글 2개와 `totalCount: 2`를 받는다
- When  B가 같은 요청에 `media=IMAGE`를 붙인다
- Then  이미지 있는 공개 글 1개와 `totalCount: 1`을 받는다

#864-S12 정상: 작성자 본인 [테스트]
- When  A가 `GET /posts?authorId=<A>&size=20`을 부른다
- Then  글 3개와 `totalCount: 3`을 받는다
- Then  숨긴 글은 `hidden: true`와 제목만 있고 `preview`·`thumbnailUrl`·`commentCount`는 null이다
- Then  공개 글은 `hidden: false`이고 나머지는 지금과 같다
- When  A가 같은 요청에 `media=IMAGE`를 붙인다
- Then  이미지 있는 글 2개와 `totalCount: 2`를 받는다

## 8. 숨긴 글 화면 (#864-R8)
작성자가 자기 숨긴 글을 열면 본문·사진·댓글·수정 대신 제목, 숨김 안내, 삭제 버튼만 본다.

#864-S13 정상: 응답 변환 [테스트]
- Given 상세 응답이 `hidden: true`, 제목, `hiddenNotice`, `body: null`, `attachments: []`, `commentCount: null`이다
- When  화면에서 쓰는 모양으로 바꾼다
- Then  오류 없이 숨긴 글로 바뀌고 제목과 안내 문구가 남는다
- Given 공개 글 응답(`hidden: false`)의 `commentCount`가 null이다
- Then  지금처럼 `INVALID_RESPONSE`다
- Given 목록 응답에 공개 항목(`hidden: false`)과 숨긴 항목(`hidden: true`, 제목, `preview`·`thumbnailUrl`·`commentCount`는 null)이 섞여 있다
- When  화면에서 쓰는 모양으로 바꾼다
- Then  오류 없이 두 항목이 모두 남고, 숨긴 항목은 숨긴 글로 구분된다. 공개 항목의 `commentCount`가 null이면 `INVALID_RESPONSE`다 (고침 #912: 작성자별 목록이 숨긴 항목의 댓글 수를 null로 줌)
- 지금 변환은 `commentCount: null`이면 오류를 던져, 작성자가 숨긴 글을 열면 오류 화면이 나온다

#864-S14 정상: 작성자 화면 [직접]
- Given 회원 A의 글 7을 DB에서 숨겼다
- When  A가 `/community/7`을 연다
- Then  제목, "운영 정책에 따라 숨겨진 글이에요.", 삭제 버튼만 보인다. 본문·사진·댓글·수정·신고가 없다
- When  A가 `/community/7/edit`를 연다
- Then  수정 폼 대신 같은 안내가 보인다
- Given A가 공개 글 8의 수정 폼을 열어 둔 사이 글 8을 DB에서 숨겼다
- When  A가 저장한다
- Then  "사진을 다시 올려 주세요." 대신 폼이 숨김 안내로 바뀐다. 저장 409를 받으면 글을 다시 읽고, 숨김 응답이면 안내로 바꾼다
- When  A가 상세에서 글을 지운다
- Then  지금처럼 삭제 알림 뒤 목록으로 간다
- Given A가 공개 글 9에서 자기가 쓴 댓글의 수정 폼을 열어 둔 사이 글 9를 DB에서 숨겼다
- When  A가 댓글을 저장한다
- Then  댓글 수정 응답은 404다. 화면은 글 상세를 다시 읽어 제목과 숨김 안내, 글 삭제 버튼을 표시한다 (고침 #912: 글 숨김으로 인한 404를 댓글 삭제와 구분)

## 범위 밖
- 숨김 해제, 이의 제기, 숨긴 글만 모아 보는 "내 글 목록", 댓글 자체를 숨기는 기능(#603).
- 신고 당시 이미지를 관리자가 보는 경로. #865에서 한다.
- report 쪽 상세 조회·처리 유스케이스, `FindTargetStatesPort`로 버전을 넘기는 것, 신고 처리와 숨김을 함께 도는 원자성·경합 검사(#92-S8). 관리자 담당의 #92 상세·처리 PR에서 한다.
- 내 피드의 숨김 표시. 내 피드는 아직 서버의 작성자별 목록에 연결되지 않고 데모 데이터만 그린다([피드](../mypage/feed.md)). #864-S12의 응답(`hidden`, null인 미리보기·썸네일·댓글 수)을 읽는 변환은 3단계가 맡고, 피드를 서버에 연결하는 이슈가 그 숨긴 항목을 화면에 그린다. (고침 #912: 변환이 빠지면 숨긴 항목 하나 때문에 목록 전체를 읽지 못함)
- 데모 세션의 숨긴 글. 데모는 지금도 숨긴 글을 작성자에게도 "게시글을 찾을 수 없어요"로 보여 주고, 서버 응답 타입을 쓰지 않는다.

## 작업 순서
PR 5개를 각각 #864의 서브 이슈로 올린다. 숨김 입력 포트(4단계)를 마지막에 두는 것은, 포트가 생기면 #92 처리 PR이 글을 숨길 수 있으므로 그 전에 숨긴 글을 막는 백엔드와 그 글을 그리는 프론트엔드가 모두 배포돼 있어야 하기 때문이다. 3단계까지는 글을 숨길 방법이 없어서, 테스트와 직접 확인은 숨김 시각을 DB에 직접 넣는다.

### 1단계 #910 글 상태에 버전 (PR 1, S1)

- 관리자 상세 PR에 앞서 올린다. report는 `ListPostStatesUseCase.list`의 기존 서명과 결과의 `postId()`, `state()`를 쓴다
- 파일: `community/application/port/in/PostStateResult.java`, `port/out/LoadPostStatesPort.java`, `service/ListPostStatesService.java`, `adapter/out/persistence/PostJpaRepository.java`(`findStateRowsByIdIn`)·`PostPersistenceAdapter.java`(`findStateRows`)
- 확인: `./gradlew test --tests 'com.pawmento.report.ReportListScenarioTest'`와 S1을 더한 `PostScenarioTest`

### 2a단계 #911 숨김 상태와 글 자체 (PR 2, S6~S8)

- 파일: `PostJpaEntity.java`(`hiddenAt`), `domain/Post.java`(숨김 상태, 수정 409), `PostStateResult.State`(`HIDDEN`), 상태 판정(`ListPostStatesService`), 공개 목록 쿼리(`PostJpaRepository`, `PostPersistenceAdapter`)
- 상세(`GetPostService`, `PostLookup`, `PostResult`, `PostResponse`), 수정(`EditPostService`, 비작성자 404), 삭제(`DeletePostService`, 숨긴 글도 읽고 비작성자에게는 404), 신고 접수 조회(`findSnapshotRows`, `findReportAttachmentRows`)
- report의 `PostReportTargetAdapter.toTargetState`에는 `HIDDEN` 한 줄만 더한다. enum에 값이 늘면 컴파일이 깨지기 때문이다. 관리자 담당 리뷰를 받는다
- 문서: [community README](README.md)의 `posts` 표에 `hidden_at`을 더하고 `version` 설명에 "숨길 때도 오른다"를 적는다
- 테스트: 기존 `PostScenarioTest`, `ReportScenarioTest`, `ReportListScenarioTest`에 케이스를 더한다
- 확인: `./gradlew test --tests '<바꾼 클래스>'` (Docker가 필요해 원격에서)

### 2b단계 #912 댓글·첨부·작성자별 목록 (PR 3, S9~S12, S15)

- 파일: 작성자별 목록·수 쿼리(`LoadPostPort`, `ListAuthorPostsService`, `PostJpaRepository`, `PostPersistenceAdapter`), 작성자별 목록 항목(`PostSummaryResult`, `PostPageResponse`)
- 댓글(`CreateCommentService`, `ListCommentsService`, `EditCommentService`의 부모 글 공유 잠금 뒤 조회(S15), `DeleteCommentService`, `CommentJpaRepository`), 첨부(`PostAttachmentJpaRepository`)
- 테스트: 기존 `AuthorPostsScenarioTest`, `PostCommentScenarioTest`, `PostAttachmentScenarioTest`에 케이스를 더한다. S15는 `PostCommentConcurrentUpdateTest`에 더한다
- 확인: `./gradlew test --tests '<바꾼 클래스>'` (Docker가 필요해 원격에서)

### 3단계 #913 숨긴 글 화면 (PR 4, S13, S14)

- 2a단계 #911 배포 뒤, 4단계 #914보다 먼저 배포한다. 수정 폼 저장 409 뒤 다시 읽어 숨김 안내로 바꾸는 흐름을 포함한다
- 파일: `frontend/features/community/api/postApi.ts`(`PostDto`, `toDetail`, 목록 항목의 `PostSummaryDto`, `toSummary`), `types/post.ts`(`PostDetail`과 `PostSummary`의 공개·숨김 구분), `components/PostList.tsx`(바뀐 `PostSummary` 타입에 맞춤), `components/PostDetail.tsx`(`ServerPostDetail`의 숨김 분기, 댓글 컴포넌트를 그리지 않음), `components/PostEditor.tsx`(`ServerPostEditForm`에서 숨긴 글이면 폼 대신 안내, 저장 409 뒤 다시 읽기), `hooks/usePosts.ts`(댓글 수 갱신은 공개 글에만), `frontend/features/community/components/ServerPostComments.tsx`(댓글 수정 404 처리)
- 지금 화면은 댓글 수정이 404를 받으면 "이미 삭제된 댓글이에요."를 표시하고 댓글을 목록에서 지운다. 수정이 404를 받으면 글 상세를 다시 읽어 숨김 응답일 때 숨김 안내로 바꾼다. 댓글만 삭제됐으면 기존 메시지를 표시하고 댓글을 목록에서 지운다.
- 테스트: `tests/community-post-api.test.ts`에 S13을 더한다. 공개·숨김 항목이 섞인 목록 응답을 포함한다
- 확인: `frontend/`에서 `npm run lint`, `npx tsc --noEmit`, `node --experimental-strip-types --test tests/community-post-api.test.ts`. S14는 로컬에서 DB에 숨김 시각을 넣고 본다

### 4단계 #914 숨김 입력 포트 (PR 5, S2~S5)

- 관리자 처리 PR에 앞서 올린다
- 파일: `community/application/port/in/HidePostForReportUseCase.java`, 구현 서비스, 숨김 저장 출력 포트와 `PostPersistenceAdapter`(버전 확인, 숨김 시각 쓰기, flush, 버전 충돌 409 변환)
- 테스트: S2~S4는 새 시나리오 테스트, S5는 `PostConcurrentUpdateTest`에 더한다
- 확인: `./gradlew test --tests '<바꾼 클래스>'` (원격에서)

## 정한 것
- 숨긴 글에 비작성자가 수정·삭제를 요청하면 403이 아니라 404다. 상세처럼 숨긴 글이 있다는 것을 알리지 않는다. 작성자는 수정 409, 삭제 204다. (#864, PR #905 리뷰)
- 숨긴 글을 그리는 프론트엔드도 이 이슈에서 한다. 백엔드가 숨긴 글을 작성자에게 새 모양으로 주는 순간 지금 화면은 오류를 내므로, 응답과 화면을 같은 계획에서 맞춘다. (#864, 계획 검토 때 결정)

## 가정
- 접근 규칙(#790)이 숨김보다 먼저다. 비로그인은 지금처럼 401, 반려동물이 없으면 403 `PET_REQUIRED`이고, 그다음에 숨김 404를 본다. 관리자 계획의 "비로그인 404"는 #790 이전 문구라 이 순서로 읽는다.
- 버전 불일치와 버전 충돌은 기존 `PostConcurrentModificationException`(409 `CONFLICT`)을 쓴다. report가 따로 구분하지 않고 같은 409로 응답하기 때문이다.
- 숨김은 `updated_at`을 바꾸지 않는다. `updated_at`은 작성자가 마지막으로 고친 시각이다.
- 숨긴 글 상세와 작성자별 목록 항목의 나머지 필드(id, 카테고리, 작성자, 작성·수정 시각)는 지금과 같다. 작성자 본인에게만 가므로 가릴 이유가 없다.
- `commentCount`는 숨긴 글에서 null이 되도록 null을 받는 타입으로 바꾼다. 공개 글은 지금처럼 숫자다.

## 참고
- `posts` 테이블은 `PostJpaEntity`와 Hibernate `ddl-auto: update`가 만든다. `hidden_at`은 null을 허용하는 컬럼이라 엔티티 필드만 더하면 기존 행은 null(공개)로 남는다. (`backend/src/main/resources/application.yml`)
- 상태 조회 쿼리는 id, 삭제 시각, 버전을 읽고 지운 글도 돌려주며, 행이 없는 id는 결과에서 빠진다. report는 빠진 id를 `MISSING`으로 바꾼다.
- report의 `FindTargetStatesPort.TargetState`와 `ListReportItemResult.TargetState`에는 이미 `HIDDEN`이 있다.
- 신고 접수용 조회 결과(`PostForReportResult`)에는 이미 버전이 있다.
- 지금 댓글 수정·삭제는 같은 조회(`CommentJpaRepository`의 `VISIBLE_COMMENTS`)를 쓴다. 숨긴 글에서 삭제만 허용하려면 삭제용 조회를 나눠야 한다.
- 글 수정의 버전 경합은 `PostPersistenceAdapter.update`가 flush하며 난 `OptimisticLockingFailureException`을 `PostConcurrentModificationException`으로 바꿔 409로 만든다. 숨김 쓰기도 같은 `@Version`으로 flush해 같은 경합에 들어간다.
