# 커뮤니티 글 사진 첨부 화면

관련 이슈: [#605](https://github.com/likelion-backendschool-9th/pawmento/issues/605) (상위 [#361](https://github.com/likelion-backendschool-9th/pawmento/issues/361))

## 한눈에
- 끝나면: 가입·로그인한 회원이 커뮤니티 글쓰기에서 사진을 5장까지 첨부하고 순서를 바꾼다. 수정 화면에서는 사진을 빼거나 더하고 순서를 바꾼다. 목록에는 첫 사진의 썸네일이, 상세에는 사진 전체가 보인다. 사진 올리기나 글 저장에 실패해도 쓴 글과 고른 사진이 남는다. 데모 계정의 사진 기능은 지금 그대로다.
- 결정 필요: 없음
- 규모: 7단계

## 1. 반려동물 없이 사진 올리기 (#605-R1)
프론트의 업로드 함수가 커뮤니티 글 사진(`purpose: COMMUNITY_POST_ATTACHMENT`)을 `petId` 없이 업로드 시작·파일 전송·상태 조회·취소한다. 일기·답변 사진은 지금처럼 `petId`가 필수다.

#605-S1 프론트 업로드 함수 [테스트]
- Given 커뮤니티 글 사진을 올리는 업로드 함수
- When  `image/jpeg` 파일 1개로 업로드 시작, 파일 전송, 상태 조회, 취소를 차례로 부른다
- Then  요청 주소가 `/media/uploads`, `/media/11/content`, `/media/11`, `/media/11`이고 `petId` 쿼리가 없다
- Then  업로드 시작 요청 본문은 `purpose: "COMMUNITY_POST_ATTACHMENT"`, `filename`, `mimeType`, `sizeBytes`이고 `locationConsent`가 없다
- Then  응답의 `petId: null`과 쿼리 없는 경로(`/api/v1/media/11/content` 등)를 받아들인다
- When  같은 함수에 `petId`가 붙은 응답이나 `?petId=` 경로가 오면
- Then  `INVALID_RESPONSE`로 거절한다
- When  일기 사진 업로드 함수를 `petId` 없이 부른다
- Then  `VALIDATION` 오류이고 요청을 보내지 않는다

백엔드 업로드 응답의 경로에 `petId` 쿼리가 붙지 않는 것은 [내 피드](../mypage/feed.md)의 #361-S8에서 확인한다.

## 2. 글쓰기에서 사진 첨부 (#605-R2)
회원이 글쓰기 화면에서 사진을 5장까지 골라 올리고, 저장 전에 순서를 바꿀 수 있다. 저장하면 화면의 순서대로 글에 첨부된다. 한도는 파일당 15MiB, 이미지(`image/jpeg`, `image/png`, `image/webp`)만이다.

#605-S2 글 API의 사진 필드 [테스트]
- When  `postApi.create({ category: "CARE", title: "노견 관절", body: "3개월 먹였어요", attachmentIds: ["11", "12"] })`를 부른다
- Then  `POST /posts` 본문의 `attachmentIds`가 숫자 `[11, 12]`다
- When  사진 없이 `create`를 부른다
- Then  본문에 `attachmentIds`가 없다
- When  서버 목록 응답 한 줄의 `thumbnailUrl`이 `/api/v1/posts/7/attachments/11/thumbnail`이다
- Then  `PostSummary.thumbnailUrl`이 같은 값이고, 서버가 `null`을 주면 `null`이다
- When  서버 상세 응답의 `attachments`가 `[{assetId: 11, contentUrl: "…/11/content", thumbnailUrl: "…/11/thumbnail"}, {assetId: 12, …}]`다
- Then  `PostDetail.attachments`는 같은 순서의 2개이고 `assetId`는 문자열 `"11"`, `"12"`다
- When  `postApi.update("7", { …, attachmentIds: [] })`를 부른다
- Then  `PUT /posts/7` 본문에 `attachmentIds: []`가 있다 (`#104-S5`의 수정 요청에 이 필드가 더해진다)

#605-S3 고를 수 있는 사진 [테스트]
- Given 글에 이미 첨부된 사진 2장
- When  사진 4장을 더 고른다
- Then  앞의 3장만 목록에 들어가고 "사진은 5장까지 첨부할 수 있어요"가 보인다
- When  16MiB 사진, `image/gif`, `audio/mp4`를 고른다
- Then  셋 다 목록에 들어가지 않고 크기·형식 안내가 보인다. 서버 요청은 보내지 않는다
- When  15MiB 이하 WebP가 `preparePhoto`에서 PNG로 바뀌며 15MiB를 넘는다
- Then  목록에 들어가지 않고 "처리한 사진이 15MB를 넘거나 형식을 확인할 수 없어요"가 보인다. 서버 요청은 보내지 않는다

#605-S4 저장·취소할 사진 고르기 [테스트]
- Given 사진 목록이 기존 사진 11, READY인 새 사진 21, 올리는 중인 새 사진 22 순서다
- When  저장할 수 있는지 묻는다
- Then  저장할 수 없고 "사진을 올리는 중이에요"를 받는다
- Given 22가 READY가 되었다
- Then  보낼 `attachmentIds`는 `["11", "21", "22"]`다
- Given 22가 실패했다
- Then  저장할 수 없고 "올리지 못한 사진을 빼거나 다시 올려 주세요"를 받는다
- Given 사진 목록이 기존 사진 11, 새 사진 21, 새 사진 23이고, 21은 저장 요청에 넣었다
- When  화면을 떠난다
- Then  취소 요청은 23에만 보낸다. 기존 사진 11과 저장 요청에 넣은 21은 취소하지 않는다
- When  기존 사진 11을 뺀다
- Then  취소 요청은 없고, 보낼 `attachmentIds`에서만 빠진다

#605-S5 사진 순서 바꾸기 [테스트]
- Given 사진 목록이 기존 사진 11, 새 사진 21, 올리는 중인 새 사진 22 순서다
- When  21을 앞으로 옮긴다
- Then  목록이 21, 11, 22 순서다
- When  22를 맨 앞으로 옮기고, 22가 READY가 된다
- Then  보낼 `attachmentIds`는 `["22", "21", "11"]`다
- When  맨 앞 사진을 앞으로, 맨 뒤 사진을 뒤로 옮긴다
- Then  목록이 바뀌지 않는다

#605-S6 글쓰기 사진 첨부 [직접]
- Given 회원 A가 로그인했다
- When  `/community/new?category=CARE`에서 사진 3장을 고른다
- Then  고른 순서대로 미리보기가 보이고, 각 사진에 올리는 중 표시와 빼기 버튼이 있다
- When  세 번째 사진의 "앞으로" 버튼을 두 번 누른다
- Then  그 사진이 맨 앞에 보인다
- When  세 장이 모두 올라간 뒤 제목·본문을 넣어 저장한다
- Then  새 글 상세로 이동하고 사진 3장이 화면에서 바꾼 순서대로 보인다
- When  올리는 중에 사진 한 장을 뺀다
- Then  그 사진은 목록에서 사라지고 저장한 글에도 없다 (그 사진의 업로드는 취소한다)

## 3. 수정에서 사진 빼기·더하기·순서 바꾸기 (#605-R3)
작성자가 수정 화면에서 기존 사진을 빼거나 새 사진을 더하고, 순서를 바꾼다. 저장하면 화면에 남은 사진만 그 순서로 글에 첨부된다.

#605-S7 사진 빼기·더하기·순서 바꾸기 [직접]
- Given 회원 A의 글 7에 사진 11, 12, 13이 첨부돼 있다
- When  A가 `/community/7/edit`를 연다
- Then  사진 3장이 미리보기로 보인다
- When  12를 빼고 새 사진 1장을 더해 저장한다
- Then  상세에 11, 13, 새 사진 순서로 3장이 보인다
- When  다시 수정에서 13을 맨 앞으로 옮겨 저장한다
- Then  상세에 13, 11, 새 사진 순서로 보이고, 목록 썸네일이 13이다
- When  사진은 그대로 두고 제목만 고쳐 저장한다
- Then  사진 3장이 13, 11, 새 사진 순서 그대로다
- When  다시 수정에서 사진을 모두 빼고 저장한다
- Then  상세에 사진이 없고, 목록 썸네일도 사라진다

## 4. 목록 썸네일 (#605-R4)

#605-S8 목록 썸네일 [직접]
- Given `CARE`에 사진 2장 글 1개와 사진 없는 글 1개가 있다
- When  회원 B가 `/community?category=CARE`를 연다
- Then  사진 글에는 첫 사진의 썸네일이 보이고, 사진 없는 글에는 빈 사진 칸이 없다

## 5. 상세 사진 (#605-R5)

#605-S9 상세 사진 [직접]
- Given 회원 A의 글 7에 사진 3장이 있다
- When  회원 B가 `/community/7`을 연다
- Then  제목 아래에 사진 3장이 저장 순서대로 보이고, 넘겨 볼 수 있다
- Then  사진이 없는 글에는 사진 영역이 없다

## 6. 실패해도 입력과 사진 유지 (#605-R6)
사진 올리기나 글 저장에 실패하면 이유를 보여 주고, 쓴 글과 고른 사진을 지우지 않는다.

#605-S10 사진 올리기 실패 [직접]
- Given 회원 A가 글쓰기에서 제목·본문을 넣고 사진 3장을 골랐다
- When  개발자 도구로 한 장의 `POST /api/v1/media/{assetId}/content`가 415를 받게 한다
- Then  그 사진에 형식 안내가 보이고, 나머지 두 장과 제목·본문은 그대로다
- Then  그 사진을 빼기 전에는 저장할 수 없다
- When  개발자 도구로 오프라인을 켜고 사진을 고른다
- Then  그 사진에 실패 안내와 다시 올리기가 보이고, 온라인으로 돌아와 다시 올리면 READY가 된다

#605-S11 글 저장 실패 [직접]
- Given 회원 A가 글쓰기에서 제목·본문과 READY 사진 2장을 준비했다
- Given 개발자 도구로 `POST /api/v1/posts`가 500을 받게 했다
- When  저장한다
- Then  폼 안에 오류 문구가 보이고 제목·본문·카테고리와 사진 2장의 미리보기가 그대로다
- When  막은 것을 풀고 다시 저장한다
- Then  같은 사진 2장이 첨부된 글이 저장된다. 사진을 다시 올리지 않는다
- 수정 화면의 `PUT` 실패도 같은 경로로 오류를 보이고 입력과 사진을 남긴다

## 7. 데모 계정 (#605-R7)

#605-S12 데모 사진 그대로 [직접]
- Given 데모로 시작한 계정
- When  커뮤니티 글쓰기·목록·상세를 연다
- Then  지금처럼 사진 한 장을 골라(1MiB까지) 브라우저 데모 글에 첨부하고, 목록과 상세에 보인다. 서버 업로드 요청은 보내지 않는다

## 범위 밖
- 피드 이미지 탭(#361-S16, #606), 반려동물 태그(#361-S17), 동영상
- 로그인하지 않은 사람의 사진 보기: 프론트 `app/(app)` 전체가 로그인을 요구하고, 이미지 경로도 401이다(#361-S11, [내 피드 정한 것](../mypage/feed.md#정한-것))
- 사진 확대 보기(전체 화면)
- 백엔드 사진 첨부 규칙: #499·#501에서 끝났다(#361-S10~S14)

## 작업 순서
1. 백엔드 업로드 응답 경로 — #361-S8 (고침 #605)
   - 파일: `backend/src/main/java/com/pawmento/media/adapter/in/web/MediaUploadResponse.java`, `backend/src/test/java/com/pawmento/media/MediaUploadScenarioTest.java`(기존 #361-S8 테스트에 경로 단언 추가), `docs/media/README.md`·`docs/mypage/feed.md`는 이 계획에서 고쳤다
   - 확인: `./gradlew test --tests '*MediaUploadScenarioTest'`
2. 프론트 업로드 함수의 `petId` 없는 커뮤니티 글 사진 — S1
   - 파일: `frontend/features/media/api/mediaUploadApi.ts`, `frontend/features/media/types/MediaUpload.ts`(`AttachmentPurpose`에 `COMMUNITY_POST_ATTACHMENT`, `petId: string | null`), 테스트 `frontend/tests/community-post-photo.test.ts`
   - 확인: `cd frontend && npm test && npx tsc --noEmit`
3. 글 API 타입과 변환 — S2
   - 파일: `frontend/features/community/types/post.ts`(`PostSummary.thumbnailUrl`, `PostDetail.attachments`, `PostInput.attachmentIds`), `frontend/features/community/api/postApi.ts`, 테스트 `frontend/tests/community-post-api.test.ts`
   - 확인: `cd frontend && npm test`
4. 커뮤니티 사진 고르기·올리기·순서 상태 — S3, S4, S5
   - 파일: `frontend/features/community/utils/postPhotos.ts`(한도·저장 가능 판단·순서 바꾸기·보낼 id·떠날 때 취소할 id), `frontend/features/community/hooks/usePostPhotos.ts`(커뮤니티 업로드 훅: 하나씩 차례로 올리기, 상태 확인, 뺀 새 사진과 화면을 떠날 때 첨부하지 않은 새 사진 취소. 기존 사진은 빼도 취소하지 않는다). `useDiaryAttachments`는 바꾸지 않는다
   - 확인: `cd frontend && npm test && npm run lint`
5. 편집기 화면 — S6, S7, S10, S11
   - 파일: `frontend/features/community/components/PostEditor.tsx`(서버 폼). 실패 문구는 공용 `mediaFailure`를 그대로 쓰고, 403 문구만 커뮤니티 훅에서 커뮤니티 문구로 덮어쓴다. 일기·답변 문구는 바꾸지 않는다. 미리보기는 `components/PhotoAttachmentCarousel.tsx`를 쓴다. 이 컴포넌트의 `PhotoSlide`에는 빼기만 있으므로 "앞으로"·"뒤로" 버튼을 선택 항목으로 더한다. 일기·답변 화면은 그 항목을 넘기지 않아 그대로다
   - 확인: `cd frontend && npm run lint && npm run build`, 로컬 백엔드로 S6·S7·S10·S11
6. 목록·상세 사진 — S8, S9
   - 파일: `frontend/features/community/components/PostList.tsx`, `PostDetail.tsx`
   - 확인: 같은 명령, 두 계정으로 S8·S9
7. 데모 확인과 `#104-S10` 고침 — S12
   - 데모 화면 코드는 바꾸지 않는다. 데모 계정으로 S12를 확인한다

## 정한 것
- 커뮤니티 글 사진 업로드 응답의 `contentPath`·`statusPath`·`previewPath`·`thumbnailPath`에 `?petId=null`이 붙는 것(`MediaUploadResponse.from`)을 이 이슈 1단계에서 백엔드로 고친다. `petId`가 없으면 쿼리를 붙이지 않는다(#361-S8, [미디어 계약](../media/README.md)에 고침 #605). 그대로 두면 응답이 `MediaPetRequest.fromQuery`가 400으로 거절하는 경로를 주고, 프론트가 커뮤니티 글 사진만 경로 검사를 건너뛰는 예외를 둬야 한다. (12/4 결정)
- 화면 시나리오는 이 문서에 `#605` 번호로 쓴다. [내 피드](../mypage/feed.md)의 #361-S16에서 "글쓰기 화면에서 이미지를 5장까지 고를 수 있다"는 #605-S6으로 옮기고, #361-S16은 피드 이미지 탭(#606)만 남긴다. #361-S8~S14(API)는 그대로 두고 이 문서에서 가리킨다.
- 수정 화면은 저장할 때 화면에 남은 사진 전체를 `attachmentIds`로 보낸다. 사진을 모두 빼면 `[]`를 보내 첨부를 모두 해제한다. 백엔드의 "생략하면 유지"는 화면에서 쓰지 않는다. 화면에 보이는 것과 저장되는 것을 같게 하려는 것이다.
- 사진 순서는 글쓰기·수정 화면에서 바꿀 수 있다. 저장하면 화면의 순서를 `attachmentIds` 순서로 보낸다. (12/4 결정)
- 업로드 상태는 커뮤니티 훅(`usePostPhotos`)을 새로 만들어 관리한다. 일기 훅 `useDiaryAttachments`는 반려동물 선택·위치와 묶여 있어 나누지 않는다. (12/4 결정)
- #605를 #607보다 먼저 올린다. #607은 겹치는 `types/post.ts`, `postApi.ts`, `PostList.tsx`, `PostDetail.tsx`를 #605가 들어간 뒤 이어받는다. (12/4 결정)
- 글쓰기·수정 화면을 떠나면 첨부하지 않은 새 사진의 업로드를 취소한다. 저장 요청에 넣은 사진은 취소하지 않는다. 취소 요청이 실패하거나 탭을 닫아 요청이 가지 않은 사진은 24시간 뒤 자동으로 지워진다(media의 `unattachedTtl`). 일기 화면(`useDiaryAttachments`의 `dispose`)과 같은 방식이고, 이미 글에 첨부된 사진은 서버가 삭제를 409로 거절한다(`DeleteMediaUploadService`). (12/4 결정)
- 수정 화면에서 기존 사진을 빼면 화면 목록과 보낼 `attachmentIds`에서만 뺀다. 취소 요청은 보내지 않는다. 첨부된 사진이라 서버가 409로 거절하고, 저장하지 않고 떠나면 글에 그대로 남아야 하기 때문이다. 저장해서 첨부가 풀린 사진은 media가 참조 수를 줄이고 0이 되면 삭제를 예약한다(`ChangeMediaReferencesService`). (12/4, #648 리뷰)
- 사진을 올리는 중이거나 올리지 못한 사진이 있으면 저장 버튼을 막는다. 실패한 사진을 조용히 빼고 저장하지 않는다.
- 데모 계정은 지금의 `PhotoPicker`(한 장, 브라우저 저장)를 그대로 쓴다. `#104-S10`의 "사진 선택이 보이지 않는다"는 데모가 아닌 계정(HTTP 세션)에서 사진 선택·사진 표시가 보이는 것으로 바뀐다 (고침 #605).

## 가정
- 사진은 고르는 즉시 한 장씩 차례로 올린다. 회원당 끝나지 않은 업로드는 5개까지(409)라 한 번에 하나씩 보내면 넘지 않는다.
- 업로드 전 검사(장수·크기·형식)는 화면 안내용이다. 최종 판단은 서버의 400·413·415와 `REJECTED`이고, 실패 문구는 `mediaFailure`를 쓴다. 403 문구의 "아이의 접근 권한" 표현은 커뮤니티에서 맞지 않으므로 커뮤니티 훅에서만 바꾼다.
- 순서 바꾸기는 각 미리보기의 "앞으로"·"뒤로" 버튼으로 한다. 끌어서 놓기는 쓰지 않는다. 키보드로도 쓸 수 있고 새 라이브러리가 필요 없다. 올리는 중인 사진도 옮길 수 있다.
- 고른 사진은 `preparePhoto`로 확인·재인코딩한 뒤 올린다. 일기와 같다.
- 화면을 열어 둔 채 24시간이 지나 사진이 자동으로 지워진 뒤 저장하면 409가 오고, 화면은 그 사진을 다시 올려 달라고 안내한다.
- 목록 썸네일과 상세 사진은 응답의 상대 경로를 `<img src>`에 그대로 쓴다. 프론트와 같은 주소(`next.config.ts`의 `/api` 프록시)라 로그인 쿠키가 붙는다.
- 사진 파일을 불러오지 못하면(404·401) 깨진 이미지 대신 빈 사진 칸을 보인다. 글 본문은 그대로 보인다.

## 참고
- 업로드 흐름: `POST /api/v1/media/uploads`(201 PENDING) → `POST /api/v1/media/{assetId}/content`(multipart, 202 PROCESSING) → `GET /api/v1/media/{assetId}`로 READY·REJECTED 확인. 커뮤니티 글 사진은 `petId`를 붙이면 400이다(#361-S8·S9).
- 한도: 글당 5장(6장 이상 400), 파일당 15MiB(413), 요청 전체 16MiB, 요청에 적은 파일 형식(`mimeType`) `image/jpeg`·`image/png`·`image/webp`(그 밖 415). 서버는 WebP를 PNG로 저장한다.
- `attachmentIds` 규칙(`EditPostService`, `PostAttachmentRequest`): 작성에서 생략하면 사진 없음, 수정에서 생략하면 유지, `[]`이면 모두 해제, JSON `null`은 400이다. 같은 사진을 순서만 바꿔 보내도 새 순서로 다시 저장하고(`PostAttachmentService.replace`, `PostAttachmentPersistenceAdapter.replace`의 `sortOrder`), 사진 참조 수는 바꾸지 않는다(`ChangeMediaReferencesService.java:49`). 남이 올린 사진·없는 id는 403, 중복·0 이하는 400, READY가 아니거나 커뮤니티 글 사진이 아니면 409다(#361-S12·S13).
- 목록 각 줄의 `thumbnailUrl`은 첫 사진의 `/api/v1/posts/{postId}/attachments/{assetId}/thumbnail`이고 사진이 없으면 `null`이다. 상세의 `attachments`는 `{assetId, contentUrl, thumbnailUrl}`를 저장 순서로 준다. 서명·만료가 없는 인증 경로이고 응답은 `private, no-store`다.
- 프론트 업로드 함수(`mediaUploadApi.ts`)는 모두 `petId`를 필수로 받고, 응답의 `petId`와 경로의 `?petId=`가 맞는지 검사한다. `AttachmentPurpose`에는 일기·답변 사진 두 값만 있다.
- `useDiaryAttachments`는 선택된 반려동물과 `petId`로 업로드한다. 답변 작성기(`ServerQuestionWriter`)가 같은 UI·훅을 위치 선택 없이 쓴다. `preparePhoto`, `PhotoAttachmentCarousel`은 `petId`가 필요 없다.
- 데모 커뮤니티는 `account.demo === true`일 때 `BrowserLifeRepository`와 `PhotoPicker`(1MiB, 데이터 URL 한 장)를 쓴다(#104-S9).
