# 내 피드

관련 이슈: [#361](https://github.com/likelion-backendschool-9th/pawmento/issues/361)

## 한눈에
- 끝나면: 하단 바의 마이페이지(`/me`)가 내가 커뮤니티에 쓴 글을 모아 보는 "내 피드"가 된다. 전체·글·사진 탭으로 나눠 보고, 커뮤니티 글에 사진을 붙일 수 있으며, 작성자를 누르면 그 사람의 피드(`/feed/닉네임-태그`)로 간다.
- 결정 필요: Q1 공개 사진 조회 경로(media), Q2 지운 글 사진 보관(신고), Q3 반려동물 태그 공개 범위
- 규모: 8단계 (1부 글만 도는 피드 4단계, 2부 사진 4단계)

## 질문
- Q1 (media): 커뮤니티 사진은 로그인 없이도 보인다. 일기 첨부처럼 부모 경로 `GET /api/v1/posts/{postId}/attachments/{assetId}/content`로 내보내고, 글이 보이는 동안만 200을 주는 방식이면 되는지. 브라우저 캐시 헤더를 어떻게 둘지 (답에 따라 #361-S11이 달라짐)
- Q2 (신고): 신고된 글을 작성자가 지우면 사진도 바로 정리할지, 관리자 처리까지 남길지. 지금 가정은 바로 정리다 (답에 따라 #361-S14가 달라짐)
- Q3 (pet): 반려동물 태그를 붙이면 글을 보는 모든 사람에게 그 아이의 이름을 보여도 되는지. 태그는 내가 OWNER·FAMILY인 아이만 고를 수 있다 (답에 따라 #361-S12가 달라짐)

## 1. 공개 프로필 (#361-R1)
닉네임과 태그로 회원의 공개 정보(id, 닉네임, 태그)를 찾는다. 이메일은 내보내지 않는다.

#361-S1 정상 [테스트]
- Given 회원 A(`nickname: "초코"`, `tag: "1234"`)가 있다
- When  `GET /api/v1/members/profile?nickname=초코&tag=1234`를 로그인 없이 부른다
- Then  200과 `{"memberId": 7, "nickname": "초코", "tag": "1234"}`를 받는다. `email`, `role`은 없다

#361-S2 없음 [테스트]
- When  없는 조합이거나, 닉네임을 바꾸기 전의 옛 태그로 부른다
- Then  404를 받는다

## 2. 작성자별 글 목록 (#361-R2)
한 회원이 쓴 글을 카테고리와 상관없이 최신순으로 본다. 목록의 작성자 정보에 닉네임·태그를 더한다.

#361-S3 정상 [테스트]
- Given A가 `CARE` 글 2개, `LIFE` 글 1개를 쓰고 그중 1개를 지웠다
- When  `GET /api/v1/posts?authorId=7&size=20`을 부른다
- Then  남은 글 2개를 최신순으로, `nextCursor: null`과 `totalCount: 2`를 받는다
- Then  목록과 상세의 각 글에 `authorNickname`, `authorTag`가 있다

#361-S4 조건 [테스트]
- When  `category`와 `authorId`를 둘 다 주거나 둘 다 주지 않는다
- Then  400과 `code: "VALIDATION"`을 받는다. 기존 `GET /posts?category=…`는 그대로 동작한다

## 3. 내 피드 화면 (#361-R3)

#361-S5 내 피드 [직접]
- Given 로그인한 A가 글을 3개 썼다
- When  하단 바의 마이페이지를 누른다
- Then  `/me`에 `초코#1234`, 게시물 3개, 내 정보 관리(`/account`)·나의 활동(`/me/activity`) 진입, 전체·글 탭이 보이고 글이 최신순이다
- Then  글을 누르면 커뮤니티 글 상세로 간다

## 4. 남의 피드 (#361-R4)

#361-S6 방문 [직접]
- Given B가 커뮤니티에서 A의 글을 본다
- When  작성자 `초코#1234`를 누른다
- Then  `/feed/초코-1234`로 가서 A의 글이 보이고, 내 정보 관리·나의 활동 진입은 없다
- When  A 자신이 `/feed/초코-1234`를 연다
- Then  `/me`로 이동한다

#361-S7 없는 피드 [직접]
- When  없는 주소나 옛 태그의 `/feed/…`를 연다
- Then  "피드를 찾을 수 없어요"와 커뮤니티로 가는 버튼이 보인다

## 5. 커뮤니티 사진 올리기 (#361-R5)
media에 커뮤니티 글 사진 용도를 더한다. 반려동물에 묶지 않는다.

#361-S8 정상 [테스트]
- Given 로그인한 A
- When  `POST /api/v1/media/uploads`에 `purpose: "COMMUNITY_POST_ATTACHMENT"`, 사진 파일 정보를 보내고(`petId` 없음) 파일을 올린다
- Then  검증 뒤 READY가 되고, 업로더 A만 미리보기를 본다

#361-S9 거절 [테스트]
- When  같은 용도로 음성 파일을 올리거나, 일기 용도인데 `petId`가 없다
- Then  415나 400을 받고 파일이 저장되지 않는다. 기존 일기·답변 업로드는 그대로다

## 6. 글에 사진 붙이기 (#361-R6)

#361-S10 정상 [테스트]
- Given A가 올린 READY 사진 2장
- When  `POST /api/v1/posts`에 `attachmentIds: [11, 12]`와 함께 글을 쓴다
- Then  상세의 `attachments`가 순서대로 2개이고, 목록 한 줄에 첫 사진의 `thumbnailUrl`이 있다

#361-S11 누구나 보기 [테스트]
- When  로그인 없이 `GET /api/v1/posts/{postId}/attachments/11/content`를 부른다
- Then  200과 사진을 받는다. 글에 붙지 않은 파일이나 다른 글의 파일 번호면 404다

#361-S12 거절 [테스트]
- When  사진 6장, 남이 올린 파일, READY가 아닌 파일, 다른 용도의 파일을 붙인다
- Then  400·403·409 중 해당 오류를 받고 글이 저장되지 않는다

#361-S13 고치기 [테스트]
- When  `PUT /api/v1/posts/{postId}`에 `attachmentIds`를 바꾸거나 빈 배열로 보낸다
- Then  사진이 바뀌거나 모두 빠지고, 빠진 사진의 참조가 풀린다. 생략하면 그대로다

#361-S14 지우기 [테스트]
- When  A가 글을 지운다
- Then  글의 사진 참조가 같은 트랜잭션에서 풀리고, media 정리 작업이 파일을 지운다

## 7. 사진 필터와 사진 탭 (#361-R7)

#361-S15 필터 [테스트]
- When  `GET /api/v1/posts?authorId=7&media=PHOTO`(또는 `TEXT`)를 부른다
- Then  사진이 있는 글만(또는 없는 글만) 받는다. 생략하면 전체다

#361-S16 사진 탭 [직접]
- When  피드의 사진 탭을 누른다
- Then  사진이 있는 글의 첫 사진이 3열 격자로 보이고, 누르면 글 상세로 간다. 글쓰기 화면에서 사진을 5장까지 고를 수 있다

## 범위 밖
- 팔로우, 좋아요, 남의 글을 모아 보는 홈 피드
- 피드 비공개·차단, 프로필 사진, 동영상·음성 첨부
- 나의 활동(`/me/activity`)의 댓글·북마크 모아 보기: 커뮤니티 후속에서 한다. 내 글은 피드가 보여 준다
- 카테고리 없이 피드에서 바로 쓰기: 글쓰기는 지금처럼 커뮤니티에서 카테고리를 골라 한다

## 작업 순서
1. 공개 프로필 API — S1, S2
   - 파일: `member/adapter/in/web`, `member/application/port/in/GetMemberProfile…`, `LoadMemberPort`
   - 확인: `./gradlew test --tests '*MemberProfile*'`
2. 작성자별 목록과 작성자 닉네임·태그 — S3, S4
   - 파일: `community/adapter/in/web/ListPostsRequest.java`, `PostPageResponse.java`, `PostResponse.java`, `community/application/service/ListPostsService.java`, 회원 이름을 읽는 출력 포트
   - 확인: `./gradlew test --tests '*Post*'`
3. 내 피드 화면 — S5
   - 파일: `frontend/app/(app)/me/page.tsx`, `features/mypage/components/FeedScreen.tsx`, `features/community/api`
   - 확인: `cd frontend && npx tsc --noEmit && npm test && npm run lint`, 직접 확인
4. 남의 피드와 작성자 링크 — S6, S7
   - 파일: `frontend/app/(app)/feed/[handle]/page.tsx`, 커뮤니티 목록·상세의 작성자 표시
5. 커뮤니티 사진 용도 — S8, S9
   - 파일: `media/domain`(용도), `media/adapter/in/web`(petId 선택), `media/adapter/out/access`
6. 글에 사진 붙이기와 공개 조회 — S10~S14
   - 파일: `community/domain/Post.java`, `post_attachment` 저장, `PostController`, media 참조 포트
7. 사진 필터 — S15
8. 사진 화면 — S16
   - 파일: 커뮤니티 글쓰기·상세, `FeedScreen.tsx` 사진 탭

## 정한 것
- 내 피드는 내가 커뮤니티에 쓴 글을 한곳에 모아 보는 곳이다. 피드 글과 커뮤니티 글은 같은 글이고, 새 테이블을 만들지 않는다. (11/30 팀 결정)
- 글쓰기는 커뮤니티에서 하고, 지금처럼 제목·카테고리가 필요하다.
- 피드는 누구나 방문할 수 있다. 사진도 커뮤니티 글을 볼 수 있는 사람은 누구나 본다(로그인 없이도).
- 커뮤니티 사진은 media에 새 용도로 만든다(media 담당과 합의). 반려동물에 묶지 않고, 반려동물은 선택 태그다.
- 사진 한도는 일기 첨부와 같다. 글당 5장, 파일당 15MiB. 사진만 받는다.
- 피드 주소에는 회원 id를 쓰지 않고 `닉네임-태그`를 쓴다.
- 글을 지우면 사진도 함께 정리한다.
- 백엔드 `mypage` 패키지는 만들지 않는다. 프로필은 member, 글 목록·첨부는 community, 파일은 media에 둔다. (docs/mypage/README.md)

## 가정
- 피드 주소는 `/feed/{닉네임}-{태그}`이고, 마지막 `-` 뒤의 숫자 4자리를 태그로 읽는다. 닉네임에 `-`가 있어도 된다.
- 닉네임을 바꾸면 태그가 새로 나와서(#137) 예전 피드 링크는 404가 된다. 바뀐 주소로 넘겨 주지 않는다.
- 프로필 API는 닉네임·태그를 경로가 아니라 쿼리로 받는다. 닉네임에 `/`가 들어가면 경로에서 `%2F`가 되는데, Spring Security 기본 방화벽이 이를 막기 때문이다.
- 게시물 수는 작성자별 목록의 `totalCount`로 보여 준다. 따로 세는 API를 만들지 않는다.
- 1부(S1~S7)는 사진 없이 먼저 끝내고 배포한다. 사진 탭은 2부에서 더한다.

## 참고
- 기존 목록 응답은 `postId, category, categoryName, title, preview, authorId, createdAt`과 `nextCursor`다. `authorId`는 이미 공개돼 있다.
- media는 지금 `petId`가 필수이고 가족만 파일을 본다. 초기 용도는 `DIARY_ATTACHMENT`, `QUESTION_ANSWER_ATTACHMENT`이고 "커뮤니티는 별도 정책을 정한 뒤 확장한다"고 되어 있다(docs/media/README.md).
- 일기 첨부 규칙: `attachmentIds` 최대 5개, 중복 거부, 수정에서 생략은 유지·빈 배열은 해제(docs/media/runtime.md).
- 커뮤니티 글 삭제는 행을 남기고 `deleted_at`을 채운다(#21-S9). 신고 화면(#92)은 지운 글을 다시 읽는다.
