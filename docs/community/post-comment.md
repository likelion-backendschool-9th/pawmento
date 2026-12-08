# 커뮤니티 글 댓글 작성·조회·수정·삭제

관련 이슈: [#365](https://github.com/likelion-backendschool-9th/pawmento/issues/365)

## 한눈에
- 끝나면: 로그인한 회원이 커뮤니티 글에 댓글을 쓰고, 자기 댓글을 고치거나 지운다. 글 상세에서 댓글을 오래된 순으로 보고, 글 카드와 상세에서 댓글 수를 본다. 서버 세션에서 공개 글의 댓글 화면을 볼 수 있다([#104-S10](post-screen.md)). 데모 세션은 지금처럼 브라우저 저장소를 쓴다.
- 결정 필요: 없음. 길이 한도·삭제 방식·페이지 나누기는 답을 받아 `정한 것`에 적었다.
- 선행 조건: 글 API(#21)와 글 화면 연결(#104)이 `develop`에 있다.
- 규모: 8단계

## 1. 댓글 쓰기 (#365-R1)
로그인한 회원이 공개 상태인 글에 댓글을 쓴다.

#365-S1 정상 [테스트]
- Given 회원 A가 쓴 글 1이 있고 회원 B가 로그인했다
- When  B가 `POST /api/v1/posts/1/comments`에 `{"body":"토닥토닥, 저도 같은 마음이었어요"}`를 보낸다
- Then  201과 `{"commentId": 1}`을 받는다
- Then  `GET /api/v1/posts/1/comments`의 맨 아래에 그 댓글이 `authorId`(B), `body`, `createdAt`과 함께 있다

#365-S2 실패: 내용 [테스트]
- When  본문이 `"   "`(공백뿐)이거나 501자인 댓글을 쓴다
- Then  400과 `code: "VALIDATION"`을 받는다. 메시지는 이유를 알려 준다(빈 댓글 / 500자 이하)
- Then  `comments`에 행이 늘지 않고 글의 댓글 수도 그대로다
- 정확히 500자이면 저장된다. 앞뒤 공백은 지우고 센다 (길이 경계 500/501자는 도메인 `Comment.create` 단위 테스트가 보고, HTTP 시나리오는 대표 거절 1건만 둔다)

#365-S3 실패: 글과 로그인 [테스트]
- When  쿠키 없이 `POST /api/v1/posts/1/comments`를 보낸다
- Then  401을 받는다
- When  없는 글이나 지운 글에 댓글을 쓴다
- Then  404와 `code: "NOT_FOUND"`를 받고 행이 늘지 않는다. 글이 지워진 뒤의 조회는 S5·S11이 본다

## 2. 댓글 보기 (#365-R2)
로그인하고 접근 가능한 반려동물이 있는 회원(관리자는 반려동물 없이도)이 글의 댓글을 오래된 순으로 보고 더 불러온다. 로그인·반려동물 조건(401, 403 `PET_REQUIRED`)은 [#790-S6](access.md#6-댓글도-같은-조건을-따른다-790-r6)이 정하고, 같은 댓글 시나리오 테스트에서 확인한다. (고침 #790: 누구나 로그인 없이 보던 것을 커뮤니티 접근 조건으로)

#365-S4 정상 [테스트]
- Given 글 1에 댓글 25개가 있다. 작성자는 닉네임 `초코#1234`인 회원이다
- When  반려동물이 있는 회원 A로 로그인해 `GET /api/v1/posts/1/comments?size=20`을 부른다 (고침 #790: 쿠키 없이 부르던 것)
- Then  200과 가장 먼저 쓴 댓글부터 20개와 `nextCursor`를 받는다
- Then  각 댓글에 `commentId`, `authorId`, `authorNickname`, `authorTag`, `body`, `createdAt`, `edited`가 있다. 탈퇴 대기 작성자의 `authorId`는 `null`이다 (고침 #859: 탈퇴 전에 받은 번호로 글과 댓글을 연결하지 못하게)
- When  `GET /api/v1/posts/1/comments?size=20&cursor=<nextCursor>`를 부른다
- Then  나머지 5개와 `nextCursor: null`을 받는다. 그사이 댓글이 새로 달려도 같은 댓글이 두 번 나오지 않는다
- When  `size=0`, `size=51`, `cursor=0`으로 부른다
- Then  400과 `code: "VALIDATION"`을 받는다

#365-S5 보이지 않는 댓글 [테스트]
- Given 글 1의 댓글 3개 중 1개를 작성자가 지웠다
- When  `GET /api/v1/posts/1/comments`를 부른다
- Then  2개만 받는다. 지운 댓글의 본문은 어디에도 나오지 않는다
- When  없는 글이나 지운 글의 댓글을 부른다
- Then  404를 받는다

## 3. 댓글 수 (#365-R3)
글 목록 카드와 상세에서 보이는 댓글 수를 서버가 센다.

#365-S6 정상 [테스트]
- Given 글 1에 댓글 3개가 있고 그중 1개를 지웠으며, 글 2에는 댓글이 없다
- When  `GET /api/v1/posts?category=CARE`와 `GET /api/v1/posts/1`을 부른다
- Then  글 1의 `commentCount`는 2, 글 2의 `commentCount`는 0이다
- 작성자별 목록(`authorId`, #361)의 공개 글도 같은 `commentCount`를 준다. 작성자 본인 목록의 숨긴 글은 `commentCount: null`이다(#864-S12). (고침 #864: 숨긴 글의 댓글 수를 가림)

## 4. 댓글 고치기·지우기 (#365-R4)
작성자만 자기 댓글을 고치거나 지운다. 고친 댓글은 수정됨으로 보인다.

#365-S7 수정 [테스트]
- Given 회원 B가 쓴 댓글 1(`"처음 글"`)이 있다
- When  B가 `PUT /api/v1/posts/1/comments/1`에 `{"body":"고친 글"}`을 보낸다
- Then  200과 고친 댓글을 받는다. `body`는 `"고친 글"`, `edited`는 `true`, `createdAt`은 그대로다
- Then  고치지 않은 댓글의 `edited`는 `false`다
- 길이·빈 입력 규칙은 S2와 같다. 내용이 그대로여도 저장하고 수정됨으로 본다

#365-S8 남의 댓글 [테스트]
- Given 공개 글에 회원 B가 쓴 댓글 1이 있고 회원 C가 로그인했다
- When  C가 댓글 1을 `PUT`하거나 `DELETE`한다
- Then  둘 다 403과 `code: "FORBIDDEN"`을 받는다
- Then  댓글 1의 내용과 목록의 위치는 그대로다
- When  쿠키 없이 `PUT`·`DELETE`를 보낸다
- Then  둘 다 401이다(`POST`의 401은 S3). 글 번호와 댓글이 가리키는 글이 다르면 404다
- 숨긴 글의 댓글 수정과 삭제는 [#864-S10](hide-reported-post.md#6-숨긴-글의-댓글과-첨부-864-r6)에서 다룬다. (고침 #864: 다른 회원의 수정·삭제 요청은 공개 글의 댓글에서 403)

#365-S9 삭제 [테스트]
- Given 회원 B가 쓴 댓글 1이 있다
- When  B가 `DELETE /api/v1/posts/1/comments/1`을 보낸다
- Then  204를 받고 목록·댓글 수에서 빠진다
- Then  DB의 댓글 1은 `deleted_at`이 채워진 채 본문이 남아 있다
- When  지운 댓글을 다시 지우거나 고친다
- Then  404를 받는다

#365-S10 동시 수정·삭제 [테스트]
- Given 댓글 1을 수정 요청이 읽었다
- Given 그 수정이 저장되기 전에 다른 요청이 댓글 1을 지웠다
- When  수정이 저장된다
- Then  수정 요청은 409와 `code: "CONFLICT"`를 받는다
- Then  DB의 댓글 1은 `deleted_at`이 채워진 채이고 본문은 지우기 전 값이다
- 두 수정이 겹치면 나중에 저장되는 쪽이 409를 받는다 (글의 #21-S14와 같은 방식)

## 5. 글이 사라질 때 (#365-R5)
글이 지워지면 그 글의 댓글도 목록에서 빠진다.

#365-S11 정상 [테스트]
- Given 글 1에 B의 댓글 2개가 있고, 작성자 A가 글 1을 지웠다
- When  `GET /api/v1/posts/1/comments`를 부른다
- Then  404를 받는다. 지운 글의 댓글은 어느 경로로도 나오지 않는다
- Then  DB의 댓글 행은 지우지 않고 그대로다. 글은 soft delete라 글이 살아나는 일은 없지만 신고 처리 때 확인할 수 있다
- 숨긴 글의 댓글 목록·작성·수정·삭제는 [#864-S9·S10](hide-reported-post.md#6-숨긴-글의-댓글과-첨부-864-r6)에서 다룬다. (고침 #864: 숨긴 글은 댓글 작성자의 삭제를 허용)

## 6. 탈퇴한 작성자 (#365-R6)
탈퇴 보관 30일 동안은 댓글을 남기고 작성자를 "탈퇴한 회원입니다"로 보인다. 하드 삭제 때 댓글도 지운다.

#365-S12 정상 [테스트]
- Given 회원 B가 글 1에 댓글 1개를 쓰고 탈퇴했다(보관 중)
- When  다른 회원이 글 1의 댓글을 본다
- Then  댓글은 그대로 보이고 `authorNickname`은 "탈퇴한 회원입니다", `authorId`와 `authorTag`는 `null`이다. B가 복구하면 원래 번호·닉네임·태그로 돌아온다 (고침 #859: 탈퇴 대기 중 작성자 번호도 가림)
- When  B가 하드 삭제된다(30일 뒤)
- Then  B가 쓴 댓글은 행까지 지워져 목록에 없다. B가 쓴 글에 달린 다른 회원의 댓글도 글과 함께 행까지 지워진다
- Given 자기 글이 없고 다른 회원의 글에만 댓글을 쓴 탈퇴 회원 C가 있고, 그중 하나는 C가 직접 지워 `deleted_at`이 찍혀 있다
- When  C가 하드 삭제된다
- Then  C의 댓글 행은 `deleted_at`이 찍힌 것도 포함해 DB에서 모두 사라진다
- 삭제 경로는 둘이다. 탈퇴 회원이 쓴 댓글은 `author_id`로, 탈퇴 회원의 글에 달린 댓글은 `post_id`로 지운다. 둘 다 기존 `PurgeMemberPostsUseCase.deleteWrittenBy` 안에서 같은 트랜잭션으로 한다(#155-S34에 같은 내용을 적는다)
- 글의 #361-S18, #511과 같은 규칙이다

#365-S15 글 하드 삭제와 댓글 등록이 겹칠 때 [테스트]
- Given 하드 삭제 대상 회원 B의 글 1이 있다
- When  글 1의 하드 삭제와 다른 회원의 댓글 등록이 동시에 들어온다
- Then  하드 삭제가 먼저 끝나면 댓글 등록은 404이고 `comments`에 행이 남지 않는다
- Then  댓글 등록이 먼저 끝나면 그 댓글도 글과 함께 지워진다
- 어느 쪽이든 글 없는 댓글 행이 남지 않는다. `post_id`에 FK가 없으므로 댓글 등록은 글 행에 공유 잠금(`for share`)을 걸고 공개 상태를 확인한 뒤 저장한다. 파기는 `PostPurgePort.lock(postId)`로 같은 글 행에 배타 잠금(`for update`)을 걸어 둘이 순서대로 처리된다. 공유 잠금이라 댓글 등록끼리는 기다리지 않는다

## 7. 글 화면 연결 (#365-R7)
서버 세션의 글 상세에서 댓글을 쓰고, 보고, 고치고, 지우고, 글 카드의 댓글 수를 본다.

#365-S13 댓글 API 함수와 응답 변환 [테스트]
- Given 서버가 `GET /api/v1/posts/1/comments?size=20`에 댓글 20개와 `nextCursor: 31`을 돌려준다
- When  `commentApi.list({ postId: "1" })`를 부른다
- Then  댓글 20개를 받는다. 각 항목의 `id`는 서버 값을 문자열로 바꾼 값이다. 서버의 `authorId`는 숫자면 문자열로 바꾸고 `null`이면 그대로 둔다. `author`는 `닉네임#태그`다(탈퇴 작성자는 "탈퇴한 회원입니다") (고침 #859: 탈퇴 대기 작성자의 번호를 가린 응답도 목록에 표시)
- Then  `nextCursor`는 `"31"`이다. 서버가 `null`을 주면 `null`이다
- When  `create`·`edit`·`remove`를 부른다
- Then  요청이 각각 `POST`·`PUT`·`DELETE` `/posts/1/comments[/id]`로 나가고, 오류 `code`가 기존 글 API와 같은 형식으로 오류 메시지가 된다
- 글 목록·상세 응답의 `commentCount`는 `PostSummary`·`PostDetail`로 변환한다

#365-S14 글 상세 [직접]
- Given 가입·로그인한 회원 B가 글 1의 상세를 연다. 글에 댓글 25개가 있다
- Then  댓글이 오래된 순으로 20개 보이고 "더 보기"가 있다. 누르면 25개가 되고 같은 댓글이 두 번 나오지 않는다
- When  B가 입력란에 댓글을 쓰고 보낸다
- Then  목록 맨 아래에 `B닉네임#태그`와 쓴 시각과 함께 붙고 상세의 댓글 수가 1 는다
- When  501자를 넣는다
- Then  저장되지 않고 "댓글은 500자 이하로 써 주세요" 같은 이유가 보인다. 빈 댓글은 보내기가 막힌다
- When  B가 자기 댓글을 고친다
- Then  내용이 바뀌고 "수정됨"이 붙는다. 남의 댓글에는 수정·삭제 버튼이 없다
- When  B가 자기 댓글을 지운다
- Then  확인 뒤 목록과 댓글 수에서 빠진다
- When  목록으로 돌아간다
- Then  글 카드에 서버의 댓글 수가 보인다
- When  내 피드 카드의 댓글 수를 눌러 `/community/1#comments`로 온다 (고침 #787: 커뮤니티 글 카드는 카드 전체가 상세 링크라 댓글 수에 따로 링크를 걸지 않음)
- Then  댓글 영역으로 스크롤되고 입력란에 포커스가 간다([feed.md](../mypage/feed.md#정한-것)). 데모 `PostDetail`의 `#comments` 처리와 같은 동작을 서버 상세(`ServerPostDetail`)에 붙인다
- 서버 세션의 `/me`는 아직 글 목록을 받지 않아(`posts={null}`) 피드 카드에서 출발하는 확인은 할 수 없다. #787에서는 `/community/1#comments`로 직접 들어와 포커스를 확인하고, 피드 카드에서 출발하는 확인은 #606이 내 글 목록을 연결한 뒤 한다
- Given 데모로 시작한 계정으로 같은 화면을 연다
- Then  댓글은 지금처럼 브라우저 저장소로 동작하고 댓글 API는 불리지 않는다
- 로그인하지 않은 사람은 앱 레이아웃이 로그인으로 안내한다([#104 범위 밖](post-screen.md#범위-밖)). 로그인 없이 댓글을 읽는 화면은 만들지 않는다. API도 로그인과 반려동물을 요구한다(고침 #790). 댓글 화면이 403 `PET_REQUIRED`를 받으면 [#790 4단계](access.md#작업-순서)의 글 화면과 같이 반려동물 선택을 다시 확인한다

## 글 API·글 화면·신고와의 관계
- **글 API(#21, [post.md](post.md))**: 댓글은 `/posts/{postId}/comments`로 글 아래에 붙인다(post.md 정한 것). 컨트롤러는 글과 같은 `PostController`에 메서드를 더한다(구조 문서의 "일반 사용자 컨트롤러는 도메인에 하나"). 글 삭제는 soft delete, 작성자 확인은 도메인 객체, 동시 수정은 `@Version`과 flush로 글과 같은 방식이다. 글 응답(`PostResponse`, 목록 항목)에 `commentCount`가 새로 생긴다. 댓글 경로는 공개 읽기 경로에 더하지 않고, 글과 같은 커뮤니티 접근 조건을 따른다([access.md](access.md)). (고침 #790: 공개 읽기 경로에 더하던 것)
- **글 화면의 S10([post-screen.md](post-screen.md) #104-S10)**: 서버 세션에서 댓글을 숨기던 것을 이 이슈가 푼다. 구현 때 S10의 "댓글이 보이지 않는다"에 `(고침 #365: 댓글 API가 생겨 서버 세션에서도 보임)`을 붙이고, 범위 밖의 "댓글 …" 줄에서 댓글 부분을 고친다. `/me/activity`의 준비 중 안내는 이번에 바꾸지 않는다.
- **신고(#112)와 숨김(#92)**: 이번에 댓글 신고는 하지 않는다(이슈 범위 밖). 그래서 `reports.target_type`에 `COMMENT`를 더하지 않는다. 댓글을 soft delete해 두면 나중에 댓글 신고를 붙일 때 지운 댓글도 확인할 수 있다([report README](../report/README.md#아직-정하지-않은-것)의 댓글 신고 항목). 댓글 목록·집계·수정 조회는 같은 글 공개 조건을 쓴다. 댓글 삭제는 별도 조회를 쓴다. (고침 #864: 숨긴 글에서도 댓글 작성자의 삭제를 허용)
- **내 피드(#361·#727, [feed.md](../mypage/feed.md))**: 댓글 수 표시와 글 카드에서 댓글 영역으로 가는 이동은 이 이슈의 글 상세 화면이 받는다(feed.md 정한 것의 "댓글은 커뮤니티 원문의 댓글 영역으로 이동해 입력란에 포커스한다"). 좋아요·북마크 수는 #364가 맡는다.

- **개인정보 안내**: 댓글 본문과 작성자 닉네임·태그가 커뮤니티를 쓰는 회원(로그인하고 반려동물이 있는 회원과 관리자)에게 보이고(고침 #790: 비로그인 공개를 막음), 직접 지운 댓글의 본문은 하드 삭제 때까지 서버에 남는다. 기능을 공개하기 전에 개인정보 수집·이용 동의와 처리방침이 안내하는 항목(지금은 글과 이미지)에 댓글의 공개 항목과 보관·파기 시점을 맞춘다. 7단계 뒤의 8단계가 맡는다.
- **작성자 표시와 #607**: 댓글 작성자의 `닉네임#태그` 표시와 피드 링크는 #365 7단계에서 먼저 만든다. #607은 글 목록·상세의 작성자를 고칠 때 그 표시를 재사용한다. 둘 다 `PostDetail.tsx`를 고치므로 나중에 하는 쪽이 충돌을 푼다.

## 범위 밖
- 대댓글, 댓글 좋아요, 댓글 신고, 댓글 알림, 댓글에 사진 첨부 (이슈)
- 로그인하지 않은 사람이 보는 글·댓글 화면: 앱 레이아웃과 API가 모두 로그인을 요구한다(#104 범위 밖, 고침 #790: API는 공개였다)
- 관리자가 남의 댓글을 지우거나 숨기는 기능
- 숨긴 글의 댓글 처리와 시나리오는 [#864의 숨김 계획](hide-reported-post.md#6-숨긴-글의-댓글과-첨부-864-r6)에서 다룬다.
- 내가 쓴 댓글 모아 보기(`/me/activity`의 댓글 목록, 이슈 시나리오 6): 기획에서 뺐다. 내 댓글 목록 API도 만들지 않는다
- 검색, 인기순 정렬, 댓글 정렬 바꾸기

## 작업 순서
[백엔드 구조 문서](../backend-architecture.md)의 "안쪽부터" 순서를 따른다. 백엔드 명령은 `backend/`, 프론트엔드 명령은 `frontend/`에서 실행하고, 검사는 바꾼 범위만 고른다([테스트 문서](../testing.md#검사-선택과-재실행)). 1단계는 DB와 웹 없이 단위 테스트로 확인한다. 코드는 이 계획 문서 PR이 승인된 뒤 시작하고, 단계마다 보고하고 허락받은 뒤 다음 단계로 간다.

#787(댓글 화면)은 #785(회원 하드 삭제 때 댓글 정리) 뒤에 머지한다. #785 전에는 하드 삭제된 회원이 남의 글에 단 댓글이 목록과 댓글 수에 남아, 30일 뒤 커뮤니티 글까지 지운다는 탈퇴 안내와 어긋난다.

1. 도메인: `Comment`, 도메인 예외 — S2(길이 경계)
   - 파일: `community/domain/Comment.java`, `community/domain/exception/{InvalidCommentException,NotCommentAuthorException}.java`, 테스트 `community/domain/CommentTest.java`
   - 확인: `./gradlew test --tests '*CommentTest'`
2. 포트와 서비스: 댓글 쓰기·목록·고치기·지우기 유스케이스, Command·Query·Result, 출력 포트, 서비스 — S1, S3(없는 글), S7, S8, S9의 서비스 흐름. 서비스 단위 테스트는 쓰지 않고 5단계 시나리오 테스트가 본다
   - 파일: `community/application/port/in/*Comment*`, `port/out/{Save,Load,Update}CommentPort.java`, `application/service/*Comment*Service.java`, `application/exception/{CommentNotFoundException,CommentConcurrentModificationException}.java`
   - 확인: `./gradlew compileJava` (동작은 5단계의 시나리오 테스트로 확인)
3. 영속성 어댑터: `comments` 테이블(`CommentJpaEntity`, `@Version`), 리포지토리, 기존 `PostPersistenceAdapter`에 댓글 메서드를 더한다(저장 직후 `flush`. 댓글 쿼리가 글의 공개 조건을 같이 보므로 영속성 어댑터를 나누지 않는다. 구조 문서의 "일반 사용자 영속성 어댑터는 도메인에 하나"), 댓글 목록 커서 쿼리, 글 목록·상세의 댓글 수 집계 쿼리(글 id 묶음으로 한 번), 글의 공개 상태 조건, 회원 하드 삭제 때 댓글 삭제(`author_id`·`post_id` 두 경로), 댓글 등록 때 글 행 공유 잠금 — S4·S5·S6·S11·S12의 쿼리, S10(버전 충돌)
   - 파일: `community/adapter/out/persistence/{CommentJpaEntity,CommentJpaRepository}.java`, `PostPersistenceAdapter`(댓글 저장·조회·댓글 수), `PurgeMemberPostsService`(댓글 삭제 연결), 닉네임 읽기는 `adapter/out/member/PostAuthorAdapter` 재사용
   - 확인: `./gradlew compileJava` (동작은 5단계의 시나리오 테스트로 확인)
4. 웹 어댑터: `PostController`의 댓글 메서드, Request·Response, 목록 조건(`size` 1~50·기본 20, `cursor` 1 이상), `PostResponse`·목록 항목에 `commentCount`. 댓글 서비스는 글 서비스와 같이 먼저 `CommunityAccess`를 부른다([access.md](access.md) 1단계). `PublicEndpoints`에는 더하지 않는다 (고침 #790: 공개 읽기 경로에 더하던 것) — S2·S3·S4의 웹 검증, #790-S6
   - 파일: `community/adapter/in/web/{PostController,*Comment*Request,*Comment*Response}.java`, `PostResponse.java`, `PostPageResponse.java`
   - 확인: `./gradlew compileJava`
5. 시나리오 테스트 — S1~S12, S15 (API 전체)
   - 파일: `community/PostCommentScenarioTest.java`(`@DisplayName("#365-S1 …")`, 테스트마다 글·댓글을 지우고 카테고리는 남긴다), `community/PostCommentConcurrentUpdateTest.java`(S10, `PostConcurrentUpdateTest` 방식)
   - 확인: `./gradlew test --tests '*PostComment*'` (Docker가 필요한 테스트는 원격 도커에서 바꾼 클래스만)
6. 프론트엔드 댓글 API와 세션별 출처 — S13
   - 파일: `frontend/features/community/api/commentApi.ts`, `frontend/features/community/types/*`(`commentCount`), `frontend/features/community/source.ts`, `frontend/app/composition.ts`, 테스트 `frontend/tests/community-comment-api.test.ts`(`test("#365-S13 …")`)
   - 확인: `cd frontend && npx tsc --noEmit && npm run lint && node --experimental-strip-types --test tests/community-comment-api.test.ts`
7. 글 상세 댓글 화면과 글 카드 댓글 수 — S14
   - 파일: `frontend/features/community/components/PostDetail.tsx`의 `ServerPostDetail`(서버 상세, `#comments` 포커스 포함), `PostList.tsx`, 댓글 입력·목록·수정 컴포넌트, `docs/community/post-screen.md`(#104-S10 고침)
   - 확인: `cd frontend && npx tsc --noEmit && npm run lint`, HTTP 계정과 데모 계정으로 S14 직접 확인
8. 개인정보 안내 — 공개 전 확인(문서 작업)
   - 파일: 개인정보 수집·이용 동의와 처리방침 문서(위치는 구현 단계에서 확인), 댓글의 공개 항목(본문·닉네임·태그)과 직접 지운 댓글의 보관 범위·파기 시점
   - 확인: 안내 문구가 S4·S9·S12의 동작과 맞는지 읽어 대조

## 정한 것
- 댓글 길이는 1~500자다. 앞뒤 공백을 지우고 센다. 댓글은 짧은 위로와 경험 나눔이라 글 본문(5000자)의 1/10로 두었고, 한도를 늘리는 것은 쉽지만 줄이는 것은 이미 쓴 댓글 때문에 어렵다. (#365, blu 답)
- 지운 댓글은 soft delete한다(`deleted_at`). 글과 같은 방식이고, 목록·댓글 수에서는 빠진다. 나중에 댓글 신고를 붙일 때 지운 댓글도 확인할 수 있다. 개인정보를 완전히 지우는 시점은 탈퇴 30일 하드 삭제(#511·#155)가 맡는다. (#365, blu 답)
- 목록은 커서 방식이다. 글 상세 댓글은 오래된 순(`id > cursor` 오름차순)이다. `size`는 1~50, 기본 20이고 글 목록과 같다. 댓글이 새로 달려도 다음 페이지가 밀리지 않고, 프론트의 "더 불러오기"를 다시 쓴다. (#365, blu 답)
- 댓글 API는 `PostController`에 메서드를 더한다. 구조 문서가 일반 사용자 컨트롤러를 도메인에 하나만 두라고 해서 따른다. 경로는 글 아래(`/posts/{postId}/comments`)다. 글 사진 경로를 받는 `PostAttachmentController`가 이미 따로 있지만 구조 문서의 예외로 정해진 것인지는 확인하지 못했다. 댓글은 그 예를 따르지 않는다. (#21 정한 것에 이어)

## 가정
- 댓글 테이블은 `comments`다: `id`, `post_id`, `author_id`, `body`(500자), `created_at`, `edited_at`(고치지 않았으면 `null`), `deleted_at`, `version`. `edited`는 `edited_at`이 있는지로 준다. `post_id`는 FK 없이 같은 도메인의 `posts.id`를 가리키고, 작성자는 `member.id`다(`posts`와 같다).
- 댓글 목록과 집계는 공개 글의 댓글만 읽는다. 글 작성자에게 보이는 숨긴 글의 상세와 작성자별 목록 항목은 `commentCount: null`을 준다. (고침 #864: 숨긴 글의 댓글 수를 가림)
- 지운 글의 댓글 목록·작성·수정·삭제는 모두 404다. 숨긴 글의 댓글 목록·작성·수정도 404다. 숨긴 글에서 댓글 작성자가 자기 댓글을 삭제하면 204다. 글 작성자를 포함한 다른 회원의 삭제는 404다. 숨김 안내는 글 작성자의 상세에만 표시한다. (고침 #864: 숨긴 글에서 댓글 작성자의 삭제를 허용)
- 닉네임은 글과 같이 member의 `ListMemberProfilesUseCase`와 `FindWithdrawnMembersUseCase`를 `PostAuthorAdapter` 자리에서 읽는다. 목록 한 번에 작성자 id 묶음으로 읽어 댓글마다 부르지 않는다.
- 회원 하드 삭제의 댓글 삭제는 `PurgeMemberPostsService`와 같은 트랜잭션 자리(`Propagation.MANDATORY`)에서 한다. 탈퇴 문서([withdrawal.md](../member/withdrawal.md))는 현재 댓글을 다루지 않아, 구현 단계에서 member 쪽 호출이 바뀌는지는 확인해야 한다. (확인 안 함)
- 댓글 작성은 글 하나에 횟수 제한을 두지 않는다. 도배는 신고·관리 기능이 생길 때 다룬다.
- 같은 댓글을 두 번 보내는 연타는 막지 않는다. 두 번 쓰면 두 개가 생긴다. 글쓰기(#21)와 같다.
- 수정 요청은 `PUT`으로 `body`만 보낸다. 지운 댓글과 글 번호가 다른 댓글은 404다.
- 댓글 수정은 댓글을 읽기 전에 글 행에 공유 잠금(`FOR SHARE`)을 건다. 삭제용 조회는 글 상태를 확인하고, 숨긴 글에서는 요청 회원이 쓴 댓글만 찾는다. 조회 직후 글이 지워지면 댓글 삭제는 204로 끝날 수 있다(#784). (고침 #864: 글 숨김이 먼저 커밋되면 댓글 수정을 404로 거절)
- 시나리오 테스트는 같은 Spring 컨텍스트를 쓰는 테스트와 DB를 같이 쓰므로(#219), 테스트마다 `comments`와 `posts`를 지운다.
- 구현 계획에 쓴 파일 이름과 클래스 이름은 현재 코드(`community/` 아래 `PostController`, `LoadPostPort`, `PostAuthorAdapter`, `PurgeMemberPostsService`)를 읽고 정했고, 구현 때 어긋나면 이 문서를 고친다.

## 참고
- 글 API는 `/api/v1/posts`이고 공개 GET 경로는 `PublicEndpoints`에 실제 경로로만 적는다(`/posts`, `/posts/categories`, `/posts/{postId:\d+}`). 와일드카드로 열지 않는 이유는 [post.md 가정](post.md#가정)에 있다.
- 글 상태 조회(`PostStateResult`)의 상태는 `VISIBLE`·`HIDDEN`·`DELETED`다. [글 상태 판정](hide-reported-post.md#3-상태-판정-순서-864-r3)
- 신고 대상 종류에 `COMMENT`는 댓글 신고가 생길 때 더한다([report README](../report/README.md#정한-것), [post-report.md](../report/post-report.md)). 이번에는 더하지 않는다.
- 프론트 데모의 댓글 타입은 `Comment`(`id`, `postId`, `authorId`, `author`, `body`, `createdAt`)다(`frontend/features/community/types/community.ts`). 데모 세션의 동작은 바꾸지 않는다.
- 내 피드의 글 카드 댓글 영역 이동 계약은 [feed.md](../mypage/feed.md#정한-것)에 있다.
