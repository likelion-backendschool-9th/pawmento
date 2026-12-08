# 글 좋아요와 북마크

관련 이슈: [#364](https://github.com/likelion-backendschool-9th/pawmento/issues/364) (계획 [#941](https://github.com/likelion-backendschool-9th/pawmento/issues/941), 개발 [#942](https://github.com/likelion-backendschool-9th/pawmento/issues/942)~[#946](https://github.com/likelion-backendschool-9th/pawmento/issues/946))

## 한눈에
- 끝나면: 커뮤니티 글을 볼 수 있는 회원이 글 목록·상세·내 피드에서 좋아요와 북마크를 누르고, 좋아요·댓글·북마크 수를 본다. 내 피드(`/me`)의 좋아요·북마크 탭에는 내가 누른 글이 최근에 누른 순으로 모인다.
- 결정 필요: Q1 개인정보 동의 버전을 올릴지(법무·동의 담당)
- 규모: 5단계 (서브 이슈 #942~#946이 한 단계씩 맡는다)

## 질문
- Q1 (법무·동의 담당): 수집·이용 동의 본문에 좋아요·북마크 기록을 더하면(정한 것의 개인정보 안내) 서버 `ConsentPolicy`의 PRIVACY 버전을 올리고 기존 회원에게 다시 동의를 받아야 할까요? 서비스 이용 중 자동으로 생기는 기록이라 처리방침만 고치고 동의 버전은 그대로 두는 안도 있다. #942를 머지하기 전에 답이 필요하다. (답에 따라 #364-S11과 작업 순서 1단계의 파일이 달라짐)

## 1. 좋아요 (#364-R1)
글을 볼 수 있는 회원은 글에 좋아요를 누르고 취소한다. 같은 회원은 한 글에 한 번만 센다.

#364-S1 누르기와 취소 [테스트]
- Given 회원 A가 로그인했고 반려동물이 1마리 있다
- Given 글 10의 좋아요 수가 0이다
- When  A가 `PUT /api/v1/posts/10/like`를 보낸다
- Then  200과 `{"liked": true, "likeCount": 1}`을 받는다
- When  A가 `DELETE /api/v1/posts/10/like`를 보낸다
- Then  200과 `{"liked": false, "likeCount": 0}`을 받는다

#364-S2 여러 번 보내도 한 번 [테스트]
- Given A가 글 10에 아직 좋아요를 누르지 않았다
- When  A가 `PUT /api/v1/posts/10/like`를 동시에 2번 보낸다
- Then  두 요청 모두 200과 `"liked": true`를 받는다
- Then  `post_likes`에 (글 10, A) 행이 1개다
- Then  글 10 상세의 `likeCount`는 1이다
- When  A가 `DELETE`를 2번 보낸다
- Then  두 요청 모두 200과 `"liked": false`를 받고 행은 0개다

#364-S6 지우거나 숨긴 글 [테스트]
- Given 글 11은 지워졌고, 글 12는 숨겨졌고, 글 13은 없다
- When  A가 세 글에 `PUT`이나 `DELETE`로 `/like`, `/bookmark`를 보낸다
- Then  모두 404를 받고 행이 생기지 않는다
- 좋아요 경로는 #942가, 북마크 경로는 #943이 확인한다
- 로그인하지 않으면 401, 반려동물이 없으면 403 `PET_REQUIRED`다. [접근 제한](access.md) 테스트(`CommunityAccessScenarioTest`)의 GET 경로 목록과 별도로 `PUT` 요청 확인을 더한다

## 2. 좋아요 수 (#364-R2)
글을 볼 수 있는 회원은 목록 카드와 상세에서 좋아요 수와 내가 눌렀는지를 본다.

#364-S3 수와 내 상태 [테스트]
- Given 글 10에 A와 B가 좋아요를 눌렀다
- When  A가 `GET /api/v1/posts?category=LIFE`와 `GET /api/v1/posts/10`을 부른다
- Then  두 응답의 글 10에 `likeCount: 2`, `liked: true`가 있다
- When  좋아요를 누르지 않은 C가 같은 요청을 보낸다
- Then  `likeCount: 2`, `liked: false`를 받는다
- 작성자가 보는 숨긴 글은 `commentCount`처럼 반응 값이 모두 `null`이다

## 3. 북마크 (#364-R3)
글을 볼 수 있는 회원은 글을 북마크하고 해제한다. 북마크 여부는 본인에게만 보인다.

#364-S4 북마크와 해제 [테스트]
- Given A가 글 10을 북마크하지 않았다
- When  A가 `PUT /api/v1/posts/10/bookmark`를 보낸다
- Then  200과 `{"bookmarked": true, "bookmarkCount": 1}`을 받는다
- When  B가 글 목록과 글 10 상세를 본다
- Then  B의 응답은 `bookmarked: false`, `bookmarkCount: 1`이다. A가 북마크했다는 정보는 어디에도 없다
- When  A가 `DELETE /api/v1/posts/10/bookmark`를 보낸다
- Then  200과 `{"bookmarked": false, "bookmarkCount": 0}`을 받는다

## 4. 내가 누른 글 목록 (#364-R4)
회원은 자기가 좋아요하거나 북마크한 글을 따로 모아 본다. 다른 회원의 목록은 볼 수 없다.

#364-S5 최근 누른 순 [테스트]
- Given 글 1, 2, 3이 이 순서로 쓰였다
- Given A가 글 2, 3, 1 순서로 북마크했다
- When  A가 `GET /api/v1/posts/bookmarked?size=2`를 부른다
- Then  글 1, 3을 이 순서로 받고 `nextCursor`가 있다
- When  그 커서로 다시 부른다
- Then  글 2를 받고 `nextCursor: null`이다
- 글 작성 순서와 반응 순서를 다르게 두어, 글 작성 순서로 잘못 정렬하면 실패하게 한다
- `GET /api/v1/posts/liked`도 같은 모양이다. 요청한 회원 자신의 목록만 주며 회원 번호를 받는 인자는 없다

#364-S12 지우거나 숨긴 글은 목록에서 빠짐 [테스트]
- Given A가 글 1, 2, 3에 좋아요와 북마크를 눌렀다
- When  글 2의 작성자가 글을 지우고, 관리자가 글 3을 숨긴다
- Then  A의 좋아요·북마크 목록에는 글 1만 남는다
- Then  `post_likes`·`post_bookmarks`의 글 2, 3 행은 남아 있다(정한 것)

#364-S8 하드 삭제 [테스트]
- Given A가 글 10(B의 글)에 좋아요·북마크를 눌렀고, B가 글 20(A의 글)에 좋아요를 눌렀다
- When  A가 탈퇴하고 30일 뒤 하드 삭제된다
- Then  `post_likes`·`post_bookmarks`에서 회원 A의 행과 글 20의 행이 모두 지워진다
- Then  글 10의 `likeCount`는 1 줄어든다
- 보관 중 30일 동안에는 행을 그대로 둔다(정한 것)
- `post_likes` 정리는 #942가, `post_bookmarks` 정리는 #943이 각 테이블의 쓰기 API와 함께 넣는다

#364-S9 하드 삭제와 동시에 누른 좋아요 [테스트]
- Given A의 글 20을 하드 삭제하는 트랜잭션이 글 20 행을 잠갔다
- When  B가 그 사이에 `PUT /api/v1/posts/20/like`를 보낸다
- Then  B의 요청은 하드 삭제가 끝날 때까지 기다린 뒤 404를 받는다
- Then  `post_likes`에 글 20을 가리키는 행이 없다
- 글 숨김과 동시에 누른 좋아요도 같은 잠금으로 순서가 정해진다. 숨김이 먼저 커밋되면 404다
- 좋아요 경로는 #942가, 북마크 경로는 #943이 확인한다

## 5. 글 화면 연결 (#364-R5)
서버 세션의 커뮤니티 글 목록과 상세에서 좋아요·북마크를 토글하고 수를 본다. [#104-S10](post-screen.md)에서 숨긴 것을 다시 붙인다.

#364-S13 글 화면의 좋아요·북마크 [직접]
- Given 로그인한 A가 서버 세션으로 `LIFE` 글 상세를 연다
- When  하트를 누른다
- Then  하트가 채워지고 수가 1 늘어난다. 새로고침해도 유지된다
- When  다시 누른다
- Then  하트가 비고 수가 돌아온다
- When  북마크를 누른다
- Then  북마크가 채워진다. 다른 회원 B로 열면 B의 북마크는 비어 있다
- Then  목록 카드에 좋아요·댓글 수가 보인다
- 요청이 실패하면 표시를 누르기 전 상태로 되돌리고 오류 안내를 띄운다

#364-S10 문구 없는 하트 [직접]
- When  A가 `MEMORY` 글과 `LIFE` 글의 상세와 목록 카드를 연다
- Then  두 글 모두 하트 아이콘과 수만 보이고 "좋아요" 글자는 보이지 않는다
- Then  스크린 리더는 하트 버튼을 "좋아요"·"좋아요 취소"로 읽는다

#364-S11 개인정보 안내 [직접]
- When  `/privacy-policy`와 `/terms/privacy`를 연다
- Then  이용 중 수집 항목에 "좋아요·북마크 기록(누른 글, 누른 시각)"이 있다
- Then  탈퇴 때 파기 절에 탈퇴한 회원의 기록과 그 회원의 글에 남은 기록은 보관 기간이 끝나면 지운다고 적혀 있다

## 6. 내 피드 연결 (#364-R6)
내 피드(`/me`)의 좋아요·북마크 탭에서 실제 목록을 보고, 피드 카드에서도 반응한다. 방문자 피드에는 두 탭이 없다.

#364-S7 내 피드 [직접]
- Given A가 글 3개를 북마크하고 2개에 좋아요를 눌렀다
- When  A가 `/me`의 북마크 탭을 연다
- Then  글 3개가 최근 북마크한 순으로 보인다
- When  좋아요 탭을 연다
- Then  글 2개가 보인다
- When  카드의 하트를 눌러 취소한다
- Then  수가 줄고 하트가 빈다. 탭을 다시 열면 그 글이 빠져 있다
- When  카드의 댓글을 누른다
- Then  커뮤니티 글 상세의 댓글 영역으로 가서 입력란에 포커스한다
- When  B가 `/feed/A닉네임-태그`를 연다
- Then  게시글·앨범 탭만 보인다(#361-S6)
- When  A가 `/me/activity`의 좋아요·북마크 진입을 누른다
- Then  `/me`의 해당 탭으로 간다

## 범위 밖
- 인기순 정렬, 좋아요한 사람 목록, 좋아요 알림, 댓글 좋아요: #364에서 하지 않는다.
- 다른 회원의 좋아요·북마크 목록 공개: 하지 않는다. 방문자 피드는 게시글·앨범만 둔다([#361-S6](../mypage/feed.md)).
- 데모 계정의 좋아요·북마크: 지금처럼 브라우저 저장소(`pawmento.life.v1`)에서 동작한다(#104-S9). 데모 데이터를 실제 계정에 보여 주지 않는다.
- 내 피드의 내 글·앨범 탭 연결: [#606](https://github.com/likelion-backendschool-9th/pawmento/issues/606)이 맡는다.
- 내 댓글 목록: 기존 활동 경로의 후속 범위다.
- 글 조회수: 세는 규칙과 저장 방식이 좋아요·북마크와 달라 별도 이슈에서 다룬다.

## 작업 순서
1. 좋아요 등록·취소와 수, 하드 삭제 정리, 개인정보 안내 — S1, S2, S3, S11, S6·S8·S9의 좋아요 부분 (#942)
   - 머지 조건: 질문 Q1의 답을 받고, 그 답에 따른 안내 개정(과 필요하면 동의 절차)을 같은 PR에 넣는다. 이 PR이 머지되면 쓰기 API가 열려 기록이 저장되기 시작하기 때문이다
   - 파일: `post_likes` 스키마 SQL(`backend/src/main/resources/db/`), `community/domain`, `community/application/service`(좋아요 서비스, `ListPostsService`·`GetPostService`의 수 집계, `PurgeMemberPostsService`), `community/adapter/out/persistence`(글 행 공유 잠금 재사용), `PostController`, `PostResponse`, `frontend/features/legal/privacyConsent.ts`, `privacyPolicy.ts`, `docs/legal/privacy-consent.md`
   - 확인: `./gradlew test --tests '*PostReactionScenarioTest' --tests '*PostReactionConcurrentTest' --tests '*CommunityAccessScenarioTest' --tests '*PostPurgeScenarioTest'`, S11 직접 확인
2. 북마크 등록·해제와 수, 하드 삭제 정리 — S4, S6·S8·S9의 북마크 부분 (#943)
   - 파일: `post_bookmarks` 스키마 SQL, 1단계와 같은 계층의 북마크 파일, `PurgeMemberPostsService`
   - 확인: 1단계와 같은 `./gradlew` 명령
3. 내가 누른 글 목록 — S5, S12 (#944)
   - 파일: `PostController`(`/posts/liked`, `/posts/bookmarked`), 목록 서비스·포트
   - 확인: `./gradlew test --tests '*PostReaction*'`
4. 글 목록·상세 화면 — S10, S13 (#945)
   - 파일: `frontend/features/community/api/postApi.ts`, `PostList.tsx`, `PostDetail.tsx`
   - 확인: `cd frontend && npx tsc --noEmit && npm test && npm run lint`, 직접 확인
5. 내 피드 탭 연결 — S7 (#946, #606 머지 뒤)
   - 파일: `frontend/features/mypage/components/FeedScreen.tsx`, `frontend/app/(app)/me/activity/page.tsx`
   - 확인: 4단계와 같은 명령, 직접 확인

## 정한 것
- 커뮤니티 화면에는 "좋아요" 글자를 쓰지 않고 하트 아이콘과 수만 둔다. 추모 글을 포함한 모든 카테고리가 같다. 글자를 빼면 추모 글에 "좋아요"가 어울리지 않는 문제가 없어지고, 카테고리마다 문구를 나눌 필요도 없다. 내 피드의 탭 이름 "좋아요"는 커뮤니티 화면 밖이라 그대로 둔다. (12/8 결정)
- 내 피드의 좋아요·북마크 탭은 두 탭 모두 내가 누른 시각의 최신순이다. 커서는 반응 행의 id다. 오래된 글에 방금 누른 반응이 목록 뒤쪽에 묻히지 않는다. (12/8 결정)
- 글을 지우거나 숨기면 반응 행은 그대로 두고, 반응 요청과 내 목록에서만 뺀다. 댓글 행을 보존하는 [글 삭제](post-comment.md) 방식과 같고, 글 삭제 트랜잭션을 키우지 않는다. 그 대신 지운 글의 반응 행은 글 작성자가 하드 삭제될 때까지 남는다. 글 숨김을 푸는 경로는 없다. (12/8 결정)
- 회원이 탈퇴해 30일 보관 중이면 그 회원의 좋아요·북마크도 그대로 두고 수에 센다. 복구하면 그대로 돌아온다. 누가 눌렀는지는 공개하지 않으므로 탈퇴 사실이 드러나지 않는다. 보관이 끝나 하드 삭제할 때는 그 회원이 누른 행과, 그 회원의 글에 다른 회원이 누른 행을 커뮤니티 작성물 파기(`PurgeMemberPostsService`)와 같은 트랜잭션에서 지운다. 각 테이블의 정리는 그 테이블에 쓰는 API와 같은 PR에 넣는다. (12/8 결정)
- 개인정보 안내를 고친다. 좋아요·북마크는 회원 번호·글 번호·누른 시각을 서버에 새로 저장하기 때문이다. 수집·이용 동의(`/terms/privacy`), 처리방침(`/privacy-policy`), [privacy-consent.md](../legal/privacy-consent.md)의 이용 중 수집 항목과 탈퇴 때 파기 절에 더한다. 기록이 처음 저장될 수 있는 #942에서 쓰기 API와 함께 고친다. 동의 버전을 올릴지는 질문 Q1이다. (12/8 결정)

## 데이터 구조

`post_likes` 테이블. `post_bookmarks`도 같은 모양이다.

| 컬럼 | 설명 |
| --- | --- |
| `id` | 행 id. 자동 증가. 내 목록의 커서로 쓴다 |
| `post_id` | 글 id (`posts.id`) |
| `member_id` | 누른 회원 id (`member.id`) |
| `created_at` | 누른 시각 |

- `(post_id, member_id)` 유니크 제약을 둔다. 등록은 `INSERT … ON CONFLICT DO NOTHING`으로 하고, 이미 있으면 아무것도 하지 않는다.
- 내 목록용으로 `(member_id, id)` 인덱스를 둔다.
- 외래 키의 `ON DELETE CASCADE`는 쓰지 않는다. 글 행은 하드 삭제 때만 지우고, 그때 반응 행을 먼저 지운다(정한 것). 하드 삭제와 동시에 들어온 등록은 글 행 잠금으로 막는다(#364-S9).

## API

| 메서드·경로 | 응답 |
| --- | --- |
| `PUT /api/v1/posts/{postId}/like` | 200 `{"liked": true, "likeCount": n}` |
| `DELETE /api/v1/posts/{postId}/like` | 200 `{"liked": false, "likeCount": n}` |
| `PUT /api/v1/posts/{postId}/bookmark` | 200 `{"bookmarked": true, "bookmarkCount": n}` |
| `DELETE /api/v1/posts/{postId}/bookmark` | 200 `{"bookmarked": false, "bookmarkCount": n}` |
| `GET /api/v1/posts/liked?cursor=&size=` | 200 `{"posts": [...], "nextCursor": n 또는 null, "totalCount": null}` |
| `GET /api/v1/posts/bookmarked?cursor=&size=` | 위와 같다 |

- 지운 글, 숨긴 글, 없는 글은 네 반응 요청 모두 404다. 로그인하지 않으면 401, 반려동물이 없으면 403 `PET_REQUIRED`다.
- 글 목록·상세·작성자별 목록의 각 글에 `likeCount`, `liked`(#942)와 `bookmarkCount`, `bookmarked`(#943)를 더한다.
- 내 목록의 `posts` 항목은 기존 글 목록 항목과 같은 모양이다. `size`는 기존 목록처럼 기본 20, 1~50이다.

## 가정
- 좋아요·북마크 등록은 `PUT`, 취소는 `DELETE`로 한다. 토글 `POST`와 달리 같은 요청을 여러 번 보내도 결과가 같아서, 연타와 두 탭(#364-S2)을 서버가 따로 막지 않아도 된다.
- 반응 경로는 글 하위 경로(`/api/v1/posts/{postId}/like`, `/bookmark`)에 둔다. 글 조회와 같은 접근 제한([access.md](access.md))을 받는다.
- 내 목록은 community가 맡는 `GET /api/v1/posts/liked`, `/posts/bookmarked`에 둔다. 요청한 회원의 목록만 주고, 다른 회원 번호를 받는 인자를 두지 않는다.
- 수는 `commentCount`처럼 요청 때 `GROUP BY`로 센다. 글 테이블에 수 컬럼을 두지 않는다. 지운 글·숨긴 글을 조회 조건으로 바로 뺄 수 있고, 동시 요청에서 수 컬럼이 어긋날 일이 없다.
- 등록·취소는 댓글 작성처럼 글 행에 공유 잠금(`for share`)을 걸고 글 상태를 확인한 뒤 반응 행을 쓴다. 하드 삭제의 쓰기 잠금(`for update`)과 글 숨김이 이 잠금과 순서대로 처리되어, 없는 글을 가리키는 행이 남지 않는다(#364-S9).
- 좋아요·북마크는 `posts.version`을 올리지 않는다. 신고 처리(#864)는 이 버전으로 글이 바뀌었는지 판단하므로, 반응 때문에 처리가 충돌하면 안 된다.
- 내 목록에는 작성자가 탈퇴 보관 중인 글도 남는다. 작성자는 카테고리 목록과 같이 "탈퇴한 회원입니다"로 보인다([#859](hide-withdrawn-author-id.md)).
- 내 목록의 커서는 반응 행 id다. 같은 글을 취소했다가 다시 누르면 새 행이 생겨 목록 맨 위로 온다.
- 화면은 누르는 즉시 표시를 바꾸고, 응답의 수로 맞춘다. 실패하면 누르기 전 상태로 되돌린다.
- 좋아요 수는 0 이상의 정수 그대로 보여 준다. 줄임 표기(1.2천)는 하지 않는다.

## 참고
- [#606](https://github.com/likelion-backendschool-9th/pawmento/issues/606)(내 피드 화면)은 이 계획을 쓸 때 열려 있고, 연결된 PR·브랜치·`작업 중` 라벨이 없다. 담당은 LuvZian·lakesole이다. 선행인 이미지 필터는 #625로 머지됐다. 지금 `FeedScreen`은 서버 세션의 내 피드에 `posts={null}`을 넘겨 좋아요·북마크 탭에 연결 준비 안내를 띄운다. 그래서 #946은 같은 파일을 고치는 #606이 머지된 뒤 시작한다. #942~#945는 #606과 상관없이 진행한다.
- 스키마는 Flyway 없이 Hibernate `ddl-auto: update`와 도메인별 기동 SQL(`backend/src/main/resources/db/`)로 만든다. 유니크 제약은 기동 SQL에 둔다.
- 동시 등록 처리의 선례는 산책 좌표다. `(walk_id, recorded_at)` 유니크 제약과 `ON CONFLICT DO NOTHING`으로 중복이면 0, 새 행이면 1을 받는다(`map/adapter/out/persistence/WalkPointJpaRepository.java`).
- 글 행 잠금의 선례는 댓글 작성(`PostJpaRepository.lockForCommentCreation`, `for share`)과 하드 삭제(`lockForPurge`, `for update`)다.
- 하드 삭제 스케줄러는 저장소 기본값이 꺼짐이다(`application.yml`의 `hard-delete`). #364-S8·S9는 스케줄러를 켜지 않고 파기 서비스를 직접 불러 확인한다(`PostPurgeScenarioTest`).
