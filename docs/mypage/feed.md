# 내 피드

관련 이슈: [#361](https://github.com/likelion-backendschool-9th/pawmento/issues/361)

## 한눈에
- 끝나면: 하단 바 오른쪽 끝(지금의 마이페이지 자리, `/me`)이 내가 커뮤니티에 쓴 글을 모두 모아 보는 "내 피드"가 된다. 내 피드는 내 글·앨범·좋아요·북마크 탭으로 나누고, 내 글은 사진 유무와 관계없이 내가 쓴 커뮤니티 글을 최신순으로 보여 준다. 다른 사람 피드는 게시글·앨범만 보여 준다. (고침 #727: #738 사용자 최종 디자인 결정을 실제 서비스 화면에도 적용) 커뮤니티에 글을 올리면 내 피드에도 바로 보인다. 커뮤니티 글에 이미지와 반려동물 태그를 붙일 수 있고, 작성자를 누르면 그 사람의 피드(`/feed/닉네임-태그`)로 간다.
- 결정 필요: Q3 반려동물 태그 공개(pet)
- 규모: 9단계 (1부 글만 도는 피드 4단계, 2부 이미지·태그 5단계)

## 질문
- Q1 (media, 답함): 커뮤니티 이미지는 로그인한 회원 누구나 본다. 부모 경로 `GET /api/v1/posts/{postId}/attachments/{assetId}/content`·`/thumbnail`로 내보내고 `PublicEndpoints`에는 더하지 않는다. 응답 헤더는 기존 첨부와 같은 `Cache-Control: private, no-store`, `X-Content-Type-Options: nosniff`다. 커뮤니티 용도 자산은 media 6개 경로 모두에서 `petId` 없이 업로더만 확인한다. (고침 #361: #362 리뷰에서 media 담당 답)
- Q2 (정함): 신고할 때 글의 이미지도 스냅샷처럼 보관한다. 신고 접수 때 신고 스냅샷에 글 이미지의 id를 저장한다([#498 계획](../report/snapshot-media.md)). 그래서 작성자가 글을 지우거나 고쳐 이미지를 빼도 신고 당시 이미지는 남는다. 글 쪽(#361-S14)은 글의 참조만 푼다. 참조 수와 `isReferenced`는 바꾸지 않고, 파일을 지우는 media 삭제 작업이 신고 스냅샷을 확인해 파일을 보존한다. 작성자에게는 신고 여부가 드러나지 않도록 신고가 없을 때와 같은 상태로 보인다. 6단계는 #501로 먼저 들어갔다. #498이 끝나기 전까지 신고된 글을 지우면 이미지도 지워진다. 신고 쪽 보존과 동시성 검증은 #498(S3, S6~S9)이 맡는다. #498 범위 밖인 관리자 이미지 열람은 관리자 상세(#92)가, 처리 1년 뒤 보관을 끝내는 일은 스냅샷 정리 작업이 맡는다. (고침 #361: 12/2 결정, #497 리뷰)
- Q3 (pet): 글에 반려동물 태그를 붙이면 글을 보는 로그인한 회원 모두에게 그 아이의 이름을 보여도 되는지 (답에 따라 #361-S17이 달라짐)

## 1. 공개 프로필 (#361-R1)
로그인한 회원이 닉네임과 태그로 다른 회원의 공개 정보(id, 닉네임, 태그)를 찾는다. 이메일은 내보내지 않는다.

#361-S1 정상 [테스트]
- Given 회원 A(`nickname: "초코"`, `tag: "1234"`)가 있고 B가 로그인했다
- When  B가 `GET /api/v1/members/profile?nickname=초코&tag=1234`를 부른다
- Then  200과 `{"memberId": 7, "nickname": "초코", "tag": "1234"}`를 받는다. `email`, `role`은 없다
- When  로그인하지 않고 같은 요청을 보낸다
- Then  401을 받는다

#361-S2 없음 [테스트]
- When  지금 아무도 쓰지 않는 닉네임·태그 조합으로 부른다
- Then  404를 받는다
- Given 회원 A(`초코#1234`)가 탈퇴해 30일 보관 중이다
- When  같은 조합으로 부른다
- Then  404를 받는다. 보관 중 30일 동안 다른 회원은 이 조합을 받을 수 없다(#155) (고침 #361: 12/2 결정)

## 2. 작성자별 글 목록 (#361-R2)
한 회원이 쓴 글을 카테고리와 상관없이 최신순으로 본다. 목록과 상세의 작성자 정보에 닉네임·태그를 더한다.

#361-S3 정상 [테스트]
- Given A가 `CARE` 글 2개, `LIFE` 글 1개를 쓰고 그중 1개를 지웠다
- When  `GET /api/v1/posts?authorId=7&size=20`을 부른다
- Then  남은 글 2개를 최신순으로, `nextCursor: null`과 `totalCount: 2`를 받는다
- Then  목록과 상세의 각 글에 `authorNickname`, `authorTag`가 있다

#361-S4 조건 [테스트]
- When  `category`와 `authorId`를 둘 다 주거나 둘 다 주지 않는다
- Then  400과 `code: "VALIDATION"`을 받는다. 기존 `GET /posts?category=…`는 그대로 동작한다
- `media` 조건(S15)은 `authorId`와 함께일 때만 받는다. `category`와 함께 주면 400이다

#361-S18 탈퇴한 작성자 [테스트]
- Given A가 글 1개를 쓰고 탈퇴했다(보관 중)
- When  다른 회원이 커뮤니티 목록과 그 글 상세를 본다
- Then  글은 카테고리 목록과 상세에 그대로 보인다. `authorNickname`은 "탈퇴한 회원입니다", `authorId`와 `authorTag`는 `null`이다 (고침 #859: 탈퇴 전에 받은 번호로 글과 댓글을 연결하지 못하게)
- Then  A가 복구하면 원래 번호·닉네임·태그로 돌아온다 (고침 #859: 복구하면 숨겼던 번호도 다시 보임)
- 작성자별 목록에서 탈퇴 대기 작성자를 확인하던 부분은 [#859-S3](../community/hide-withdrawn-author-id.md#3-작성자별-목록-859-r3)이 대신한다. `GET /api/v1/posts?authorId=번호`에 탈퇴 대기 회원의 번호를 보내면 없는 번호와 같은 200과 `posts: []`를 받는다. 첫 페이지는 `totalCount: 0`이고, 커서를 보내면 `nextCursor`와 `totalCount`가 `null`이다. 복구하면 글이 다시 나온다 (고침 #859: 탈퇴 전에 받은 번호로 글을 모으지 못하게)
- Then  A가 하드 삭제되면(30일 뒤) A의 글은 행까지 지워져 목록에 없고 상세는 404다([회원 탈퇴](../member/withdrawal.md) #155-S14). (고침 #511: 12/3 — 하드 삭제 뒤 글을 남기던 것을 삭제로)
- 하드 삭제 스케줄러는 6-3(작성물 삭제)이 들어올 때까지 꺼져 있어, 운영에서 "회원만 지워지고 글이 남은" 상태는 생기지 않는다. 회원이 없는 작성자를 "탈퇴한 회원입니다"로 보이는 것은 확인 포트(`FindWithdrawnMembersUseCase`)의 동작으로만 테스트가 본다 (고침 #511: #518 리뷰)
- 이 시나리오가 #155-S24~S26의 커뮤니티 부분을 대신한다 (고침 #361: 12/2 결정)

## 3. 내 피드 화면 (#361-R3)

#361-S5 내 피드 [직접]
- Given 로그인한 A가 글을 3개 썼다
- When  하단 바 오른쪽 끝을 누른다
- Then  `/me`의 프로필 사진 아래에 `초코#1234`가 보이고, 내 글·앨범·좋아요·북마크 탭이 이 순서로 표시된다. 기본 내 글에는 A의 커뮤니티 글만 최신순으로 보이며 게시물 개수나 별도 나의 활동 진입은 표시하지 않는다. (고침 #727: 최신 디자인에서 피드 안으로 목록을 통합하고 개수 표시 삭제)
- Then  헤더 이미지 위 반투명 프로필 수정 버튼으로 사진·헤더·닉네임·내 소개를 편집한다. 태그는 표시만 하며 수정 요청에는 포함하지 않는다. 닉네임은 기존 계정 수정 경로를 사용하고 사진·헤더·내 소개의 서버 저장 계약은 별도 후속으로 정한다. (고침 #727: 계정 화면과 프로필 편집 중복 제거)
- Then  글을 누르면 커뮤니티 글 상세로 간다
- When  커뮤니티에 새 글을 쓰고 내 피드로 돌아온다
- Then  새 글이 내 글 탭 맨 위에 보인다. (고침 #727: 게시물 개수 표시를 두지 않음)
- 데모 계정(`demo: true`)은 커뮤니티 데모와 같은 브라우저 저장소에서 데모 계정이 쓴 글을 보여 준다(#104-S9)

## 4. 남의 피드 (#361-R4)
로그인한 회원은 다른 회원의 피드를 방문한다.

#361-S6 방문 [직접]
- 진행 (#607): 커뮤니티 목록·상세에 작성자 `닉네임#태그`와 탈퇴한 작성자의 "탈퇴한 회원입니다"를 먼저 보인다(`authorLabel`, 확인 `tests/community-post-api.test.ts`의 #607-S1·S3). 목록은 글 카드 전체가 링크라 작성자를 누르는 것은 상세에서만 하고, 작성자 링크와 `/feed/…` 실제 연결은 방문 피드 연결과 함께 다음 PR에서 연다
- 진행 (#607): 피드 화면이 쓸 API 함수를 먼저 둔다(`features/mypage/api/feedApi.ts`). 피드 주소에서 닉네임·태그를 읽고, 공개 프로필이 404면 "없는 피드"(`null`)로 돌려주고, 작성자별 글 첫 페이지(최대 50개)를 숨긴 글을 빼고 피드 카드로 바꾼다(확인 `tests/feed-api.test.ts`의 #361-S6·S7·S3). 화면 연결은 다음 PR에서 한다
- 진행 (#607, #606): 실제 계정의 내 피드(`/me`)와 남의 피드(`/feed/닉네임-태그`)를 서버 글로 채운다(`FeedScreen`의 `OwnFeedProfile`과 `VisitorFeedProfile`). 형식이 아닌 주소, 없는 조합, 탈퇴한 회원은 "피드를 찾을 수 없어요"와 커뮤니티로 가는 링크를 보인다(#361-S7). 내 피드의 좋아요·북마크 탭은 최근 누른 순서대로 첫 50개까지 보여 준다. 글 카드는 서버의 좋아요·북마크 수를 보여 주고 하트와 북마크를 눌러 각각 등록하거나 취소할 수 있다. 반응 탭의 "더 보기"는 아직 없다 (고침 #946: 반응 목록과 카드 반응을 연결함). 데모 계정은 예시 작성자 피드만 연다. 글 상세의 작성자 링크와 내 주소로 들어왔을 때 `/me`로 보내기(#361-S6)는 다음 PR에서 한다
- 진행 (#607): 글 상세의 작성자를 누르면 남의 글은 `/feed/닉네임-태그`, 내 글은 `/me`로 가고, 탈퇴한 작성자는 링크 없이 글자만 보인다(`authorFeedHref`, 확인 `tests/community-post-api.test.ts`의 #607-S1·S3). 내 피드 주소(`/feed/내닉네임-태그`)로 들어오면 `/me`로 보낸다(#361-S6). 로그인 화면이 실제 화면을 여는 주소 목록(`isHttpEntryRoute`)에 `/feed/한 단계`를 더해, 실제 계정에서도 피드가 준비 중 화면 대신 열린다(확인 `tests/session-entry.test.ts`의 #391-S6, 고침 #1004: 리뷰)
- 고침 (#1062, 12/9 QA): 운영 빌드의 Next.js는 `/feed/[handle]`의 `handle`을 인코딩된 채(`%EA%B9%80…`)로 넘긴다. #1004 리뷰에서 "이미 디코딩된 값"으로 보고 풀기를 지웠더니 한글 닉네임 피드가 모두 "피드를 찾을 수 없어요"가 됐다. `decodeFeedHandle`로 한 번만 푼다. 링크가 닉네임의 `%`도 `%25`로 인코딩하므로 한 번 풀면 `%20` 같은 글자도 그대로 남고, 깨진 `%` 표기 주소는 Next.js가 경로를 맞출 때 먼저 400으로 거절해 화면까지 오지 않고, 함수에 직접 넘겨도 예외 대신 받은 값을 돌려준다(고침 #1066: 리뷰, 확인 `tests/feed-api.test.ts`의 #361-S6 12/9 QA)
- Given 로그인한 B가 커뮤니티에서 A의 글을 본다
- When  작성자 `초코#1234`를 누른다
- Then  `/feed/초코-1234`에는 A의 게시글·앨범 두 탭만 보인다. A의 좋아요·북마크 목록과 프로필 수정은 노출하지 않는다. (고침 #727: 방문자 피드는 두 탭으로 확정)
- When  A 자신이 `/feed/초코-1234`를 연다
- Then  `/me`로 이동한다
- Given 작성자가 탈퇴한 글이다
- Then  "탈퇴한 회원입니다"는 눌러지지 않는다 (고침 #361: 12/2 결정)

#361-S7 없는 피드 [직접]
- When  지금 아무도 쓰지 않는 조합이나 탈퇴한 회원의 `/feed/…`를 연다 (고침 #361: 12/2 결정)
- Then  "피드를 찾을 수 없어요"와 커뮤니티로 가는 버튼이 보인다
- 데모 계정은 제공된 예시 작성자의 피드만 방문할 수 있으며 임의 회원을 실제 조회한 것처럼 표시하지 않는다. (고침 #727: 방문자 피드 디자인도 데모에서 확인)

## 5. 커뮤니티 이미지 올리기 (#361-R5)
media에 커뮤니티 글 이미지 용도를 더한다. 이 용도의 자산은 반려동물에 묶지 않는다.

#361-S8 정상 [테스트]
- Given 로그인한 A
- When  `POST /api/v1/media/uploads`에 `purpose: "COMMUNITY_POST_ATTACHMENT"`와 이미지 파일 정보를 `petId` 없이 보내고, `POST /api/v1/media/{assetId}/content`로 파일을 올린다
- Then  검증 뒤 READY가 되고, 상태·미리보기·썸네일·삭제도 `petId` 없이 업로더 A만 쓸 수 있다
- Then  응답의 `contentPath`·`statusPath`·`previewPath`·`thumbnailPath`에 `petId` 쿼리가 없다. 일기 사진의 경로에는 지금처럼 `?petId=`가 붙는다 (고침 #605: `?petId=null`이 붙어 그 경로를 다시 부르면 400이 났다)
- 파일 수신 필터는 `petId`가 없으면 `assetId`로 자산을 읽어 업로더·용도를 확인한 뒤 multipart를 읽는다

#361-S9 거절 [테스트]
- When  커뮤니티 용도에 `petId`를 붙이거나, 일기·답변 용도에서 `petId`를 빼거나, 커뮤니티 용도로 음성 파일을 올린다
- Then  400이나 415를 받고 파일이 저장되지 않는다
- When  B가 A의 커뮤니티 자산의 상태·미리보기·파일 수신 경로를 부른다
- Then  403을 받는다. 기존 일기·답변 업로드는 그대로다

## 6. 글에 이미지 붙이기 (#361-R6)

#361-S10 정상 [테스트]
- Given A가 올린 READY 이미지 2장
- When  `POST /api/v1/posts`에 `attachmentIds: [11, 12]`와 함께 글을 쓴다
- Then  상세의 `attachments`가 순서대로 2개이고, 목록 한 줄에 첫 이미지의 `thumbnailUrl`(`/api/v1/posts/{postId}/attachments/11/thumbnail`)이 있다

#361-S11 로그인한 회원 보기 [테스트]
- When  로그인한 다른 회원 B가 `GET /api/v1/posts/{postId}/attachments/11/content`와 `/thumbnail`을 부른다
- Then  200과 이미지를 받고, `Cache-Control: private, no-store`다
- When  로그인하지 않고 부른다
- Then  401이다. 글에 붙지 않은 파일, 다른 글의 파일 번호, 지운 글이면 404다

#361-S12 거절 [테스트]
- When  이미지 6장, 남이 올린 파일, READY가 아닌 파일, 다른 용도의 파일을 붙인다
- Then  400·403·409 중 해당 오류를 받고 글이 저장되지 않는다

#361-S13 고치기 [테스트]
- When  `PUT /api/v1/posts/{postId}`에 `attachmentIds`를 바꾸거나 빈 배열로 보낸다
- Then  이미지가 바뀌거나 모두 빠지고, 빠진 이미지의 참조가 풀린다. 생략하면 그대로다

#361-S14 지우기 [테스트]
- When  A가 글을 지운다
- Then  글의 이미지 참조가 같은 트랜잭션에서 풀리고, 다른 참조가 없는 이미지는 media 정리 작업이 파일을 지운다
- Given 이미지 1장의 id를 신고 스냅샷이 저장하고 있다(Q2, [#498 계획](../report/snapshot-media.md))
- Then  작성자에게는 신고가 없을 때와 같이 `DELETED`로 보이고, 원본·썸네일 파일은 보존 표시(`files_retained_at`)와 함께 남는다(#498-S3·S5). 업로더의 상태 조회와 업로드 삭제 응답이 신고 유무에 따라 달라지지 않는다 (고침 #361: 12/2 — Q2 결정, #497 리뷰)

## 7. 이미지 필터와 앨범 탭 (#361-R7)

#361-S15 필터 [테스트]
- When  `GET /api/v1/posts?authorId=7&media=IMAGE`(또는 `TEXT`)를 부른다
- Then  이미지가 있는 글만(또는 없는 글만) 받는다. 생략하면 전체다
- 글에 첨부(`post_attachment`)가 하나라도 있으면 이미지 글이다. 첨부가 여러 장이어도 한 번만 나온다
- `totalCount`와 다음 페이지(`cursor`)도 같은 조건을 따른다. 첫 페이지에만 `totalCount`를 주는 것은 S3와 같다. 화면에 게시물 수를 표시하지 않으며 `totalCount` 응답 계약은 유지한다. (고침 #727: 최신 디자인에서 개수 표시 제거)
- `media`가 `IMAGE`·`TEXT`가 아니거나 빈 값(`media=`)이면 400 `VALIDATION`이다. 전체 조회는 `media`를 생략할 때만이다 (고침 #361: #625 리뷰)

#361-S16 앨범 탭 [직접]
- When  내 피드 또는 다른 사람 피드의 앨범 탭을 누른다
- Then  해당 작성자의 사진이 있는 글의 첫 이미지가 제목 없는 3열 격자로 탭 바로 아래에 보인다. 사진을 누르면 사진 미리보기를 연다. 내 글(방문자 화면은 게시글) 탭에서는 사진 유무와 관계없이 해당 작성자의 글이 최신순으로 섞여 보이고, 글을 누르면 커뮤니티 원문으로 간다. (고침 #727: 앨범 이름·사진 전용 격자·원문과 사진 미리보기의 동작 구분)
- 글쓰기·수정의 사진 선택과 커뮤니티 목록·상세의 사진 표시는 [커뮤니티 글 사진 첨부 화면](../community/post-photo-screen.md)(#605-S3~S12)이 맡는다 (고침 #605: 글쓰기 화면 부분을 옮김)

## 8. 반려동물 태그 (#361-R8)
글에 반려동물 한 마리를 태그한다. 태그는 글에 붙고 이미지 자산에는 붙지 않는다.

#361-S17 정상·거절 [테스트]
- Given A가 OWNER나 FAMILY인 반려동물 3번 "보리"
- When  `POST /api/v1/posts`에 `petId: 3`과 함께 글을 쓴다
- Then  상세에 `pet: {"petId": 3, "name": "보리"}`가 있다. `PUT`에서 `petId: null`이면 태그가 빠지고, 생략하면 그대로다
- When  A가 OWNER·FAMILY가 아닌 반려동물이나 없는 번호를 태그한다
- Then  403이나 404를 받고 글이 저장되지 않는다
- Given 글에 태그된 반려동물이 지워졌다
- Then  상세의 `pet`은 `null`이고 글은 그대로 보인다. 반려동물 삭제는 태그 때문에 막지 않는다

## 범위 밖
- 팔로우, 남의 글을 모아 보는 홈 피드
- 피드 비공개·차단, 동영상·음성 첨부
- 프로필 사진·헤더·내 소개의 서버 저장 API: 편집 디자인은 #727에 포함하고 실제 저장 계약은 후속으로 정한다. 닉네임 계정 수정은 기존 흐름을 유지한다. (고침 #727: UI 범위와 저장 계약 분리)
- 로그인하지 않은 사람의 커뮤니티·피드 열람: 커뮤니티 화면과 같이 로그인한 회원만 본다(#104 범위 밖)
- 좋아요·북마크 API와 실제 목록 연결은 #364에서 한다. 화면 위치는 `/me`의 좋아요·북마크 탭이다. 예전 `/me/activity`의 두 목록을 별도로 구현하지 않으며, 후속 연동에서 기존 진입은 `/me`의 해당 탭으로 안내한다. 내 댓글 등 피드에 없는 활동만 기존 활동 경로의 후속 범위로 남긴다. (고침 #727: 11/30의 활동 분리 합의를 사용자 최종 디자인으로 대체)
- 오른쪽 위 햄버거 메뉴(공지사항, 계정 설정, 로그아웃, 탈퇴, 개인정보 약관)는 별도 범위다. `/account`는 계정 관리를 유지하고 닉네임을 포함한 프로필 편집은 `/me`로 안내한다. (고침 #727: 피드에서 프로필 편집)
- 닉네임을 바꾼 회원의 예전 피드 주소 보존: 하지 않는다(가정 참고)

## 작업 순서
1. 공개 프로필 API — S1, S2
   - 파일: `member/adapter/in/web`, `member/application/port/in/GetMemberProfile…`, `LoadMemberPort`, `MemberPersistenceAdapter`
   - 확인: `./gradlew test --tests '*MemberProfile*'`
2. 작성자별 목록과 작성자 닉네임·태그 — S3, S4, S18
   - 탈퇴 확인은 member의 `FindWithdrawnMembersUseCase`(#155 7단계)를 쓴다. 이 단계에서 member 쪽 포트도 함께 만든다 (고침 #361: 12/2 결정)
   - 파일: `community/adapter/in/web/ListPostsRequest.java`, `PostPageResponse.java`(`totalCount` 새 필드), `PostResponse.java`, `community/application/service/ListPostsService.java`, 회원 이름을 읽는 출력 포트(`community/adapter/out/member`)
   - 확인: `./gradlew test --tests '*Post*'`
3. 내 피드 화면 — S5
   - 파일: `frontend/app/(app)/me/page.tsx`, `features/mypage/components/FeedScreen.tsx`, `features/community/api`
   - 확인: `cd frontend && npx tsc --noEmit && npm test && npm run lint`, 직접 확인
4. 남의 피드와 작성자 링크 — S6, S7
   - 파일: `frontend/app/(app)/feed/[handle]/page.tsx`, 커뮤니티 목록·상세의 작성자 표시
5. 커뮤니티 이미지 용도 — S8, S9
   - 파일: `media/domain`(용도), `media/adapter/in/web/MediaPetRequest.java`, `MediaUploadGuardFilter.java`(petId 없을 때 자산으로 확인), `MediaUploadController.java`, `media/adapter/out/access`
   - 문서: `docs/media/README.md`·`runtime.md`의 "petId 필수" 문장과 #79-S1에 `(고침 #361: 커뮤니티 용도는 petId 없음)`
6. 글에 이미지 붙이기와 조회 경로 — S10~S14
   - 파일: `community/domain/Post.java`, `post_attachment` 저장, `PostController`(`/attachments/{assetId}/content`·`/thumbnail`), media 참조 포트
   - 6단계는 #501로 먼저 들어갔다. #498이 끝나기 전까지 신고된 글을 지우면 이미지도 지워진다. 신고 접수 때 이미지를 확보하는 계약과 #112-S13처럼 글의 수정·삭제가 먼저 커밋되는 순서의 검증은 [#498](../report/snapshot-media.md)(S3, S6~S9)이 맡는다 (고침 #361: #497 리뷰)
7. 이미지 필터 — S15
   - 파일: `community/application/port/in/PostMediaFilter.java`, `ListPostsRequest.java`(`media`), `ListAuthorPostsQuery`, `ListAuthorPostsService`, `LoadPostPort`(`Boolean withImage`), `PostJpaRepository`(`exists`/`not exists`), `PostPersistenceAdapter`
   - 확인: `./gradlew test --tests '*AuthorPostsScenarioTest' --tests '*PostConcurrentUpdateTest'`
8. 이미지 화면 — S16
   - 파일: 커뮤니티 글쓰기·상세, `FeedScreen.tsx` 앨범 탭
9. 반려동물 태그 — S17
   - 파일: `community/domain/Post.java`(`petId`), 반려동물 권한·이름을 읽는 출력 포트, 글쓰기 화면의 아이 선택

## 정한 것
- 내 피드는 하단 바 오른쪽 끝(지금의 마이페이지 자리)에 있고, 내가 커뮤니티에 쓴 글을 모두 모아 보는 곳이다. 피드 글과 커뮤니티 글은 같은 글이고, 새 테이블을 만들지 않는다. 그래서 커뮤니티에 글을 올리면 피드에 따로 반영할 일 없이 바로 보인다. (11/30 팀 결정)
- **최신 화면 결정:** 내 피드(`/me`)는 내 글·앨범·좋아요·북마크, 다른 사람 피드(`/feed/닉네임-태그`)는 게시글·앨범만 둔다. 이는 데모 한정 구성이 아니라 실제 서비스에 적용할 화면 계약이다. 기존 전체·글·이미지 구분과 나의 활동의 좋아요·북마크 분리는 이 결정으로 대체한다. #606은 이 피드 조회 화면을, #364는 같은 탭의 실제 반응·목록 연결을 맡는다. (고침 #727: #738 사용자 최종 디자인 결정)
- 글은 제목·본문 다음 사진 순서로 표시한다. 작성자 닉네임#태그, 오른쪽 끝 날짜(yyyy.mm.dd), 좋아요·댓글 수와 오른쪽 끝 북마크 수를 보여 준다. 하트·북마크는 토글하고 댓글은 커뮤니티 원문의 댓글 영역으로 이동해 입력란에 포커스한다. 디자인과 데모 상호작용은 #727, 실제 API는 각 후속 이슈에서 연결한다. (고침 #727: 최신 글 목록 디자인)
- 마이페이지는 오른쪽 위 햄버거 메뉴로 옮겨 공지사항, 계정 설정, 로그아웃, 탈퇴, 개인정보 약관 등을 둔다. (11/30 팀 결정, 별도 이슈)
- 글쓰기는 커뮤니티에서 하고, 지금처럼 제목·카테고리가 필요하다.
- 피드·프로필·이미지는 로그인한 회원 누구나 본다. 커뮤니티 화면과 같다. (고침 #361: #362 리뷰, media 담당 답)
- 커뮤니티 이미지는 media에 새 용도로 만든다(media 담당과 합의). 이 용도의 자산에는 `petId`가 없고, media 6개 경로 모두 업로더만 확인한다.
- 반려동물 태그는 글에 붙인다(`petId`, 선택). 이미지 자산에는 붙이지 않는다.
- 태그는 글을 쓰거나 고칠 때만 OWNER·FAMILY인지 검사한다. 나중에 가족에서 빠져도 이미 붙인 태그는 그대로 둔다. 태그된 반려동물이 지워지면 상세에서 `pet: null`로 주고, 반려동물 삭제를 막지 않는다(`HasPetRecordsPort`에 더하지 않음). 태그는 기록이 아니라 표시라서, 태그 하나 때문에 아이를 지우지 못하면 이유를 알기 어렵다. (고침 #361: #362 리뷰)
- 이미지 한도는 일기 첨부와 같다. 글당 5장, 파일당 15MiB. 이미지만 받는다.
- 피드 주소에는 회원 id를 쓰지 않고 `닉네임-태그`를 쓴다.
- 글을 지우면 글의 이미지 참조를 푼다. 신고가 가리키는 이미지 파일은 남는다(Q2, #498). (고침 #361: 12/2 결정, #497 리뷰)
- `totalCount`는 `authorId` 조회의 첫 페이지(`cursor` 없음)에만 준다. 다음 페이지와 `category` 조회에는 `null`이다. 커서 페이지마다 count 쿼리가 더 돌지 않게 하려는 것이다.
- 목록의 `thumbnailUrl`은 원본이 아니라 `/thumbnail` 경로를 가리킨다. 권한은 `/content`와 같다.
- 백엔드 `mypage` 패키지는 만들지 않는다. 프로필은 member, 글 목록·첨부·태그는 community, 파일은 media에 둔다. (docs/mypage/README.md)
- 탈퇴한 회원의 글은 보관 30일 동안 남기고 작성자를 "탈퇴한 회원입니다", 태그 `null`로 보여 준다. 30일 뒤에는 글을 행까지 지운다(#511). 화면은 태그가 없으면 작성자 링크를 걸지 않는다. 탈퇴한 회원의 피드는 열지 않는다(프로필 404). (고침 #361: 12/2 결정, #155 Q2와 같음)
- 닉네임#태그는 탈퇴 보관 30일 동안 묶여 다른 회원이 받을 수 없고, 하드 삭제 뒤에 풀린다. (고침 #361: 12/2 결정)

## 가정
- 피드 주소는 `/feed/{닉네임}-{태그}`이고, 마지막 `-` 뒤의 숫자 4자리를 태그로 읽는다. 닉네임에 `-`가 있어도 된다.
- 태그는 현재 값에만 유일하다(`MemberTagGenerator`, `uk_member_nickname_tag`). 그래서 A가 닉네임을 바꾼 뒤 다른 회원이 같은 조합을 받으면, 예전 주소는 그 회원의 피드를 연다. 받아들이고 막지 않는다. (고침 #361: #362 리뷰)
- 프로필 API는 닉네임·태그를 경로가 아니라 쿼리로 받는다. 닉네임에 `/`가 들어가면 경로에서 `%2F`가 되는데, Spring Security 기본 방화벽이 이를 막기 때문이다. 프론트 `/feed/[handle]`에서 `%2F`·공백이 그대로 오는지는 4단계 구현 때 확인한다.
- 작성자별 목록 첫 페이지의 `totalCount` API 계약은 유지하지만 피드에 게시물 수는 표시하지 않는다. 별도 개수 API는 만들지 않는다. (고침 #727: 최신 디자인에 맞춰 표시 제외)
- 1부(S1~S7)는 이미지 없이 먼저 끝내고 배포한다. 이미지 탭과 태그는 2부에서 더한다.

## 참고
- 기존 목록 응답은 `posts`(`postId, category, categoryName, title, preview, authorId, createdAt`)와 `nextCursor`다. `totalCount`, `authorNickname`, `authorTag`, `thumbnailUrl`은 새로 더한다.
- `ListPostsRequest.category`는 지금 `@NotBlank`다. `PublicEndpoints.PUBLIC_READ`는 `GET /posts`, `/posts/categories`, `/posts/{postId}`만 연다. 프론트는 `app/(app)` 레이아웃 전체가 로그인을 요구한다.
- media는 모든 경로가 `MediaPetRequest.fromQuery`로 `petId`를 필수로 읽고(#79-S1), 파일 수신 필터는 multipart를 읽기 전에 `petId`로 소유권을 검사한다. 파일 응답은 `private, no-store`다.
- 일기 첨부 규칙: `attachmentIds` 최대 5개, 중복 거부, 수정에서 생략은 유지·빈 배열은 해제(docs/media/runtime.md).
- 커뮤니티 글 삭제는 행을 남기고 `deleted_at`을 채운다(#21-S9). 신고 화면(#92)은 지운 글을 다시 읽는다.
- 다른 도메인이 회원 닉네임·태그를 읽는 방법은 family의 `LoadMemberProfilesPort`·`MemberProfileAdapter`(member의 `ListMemberProfilesUseCase` 호출)를 따른다.
