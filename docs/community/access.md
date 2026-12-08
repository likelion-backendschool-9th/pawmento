# 커뮤니티 접근을 반려동물 보유 회원으로 제한

관련 이슈: [#790](https://github.com/likelion-backendschool-9th/pawmento/issues/790)

## 한눈에
- 끝나면: 커뮤니티 글·댓글 API는 로그인한 회원 중 접근 가능한 반려동물(소유 또는 가족 참여)이 1마리 이상인 회원과 관리자만 쓸 수 있다. 로그인하지 않으면 401, 반려동물이 없으면 403 `PET_REQUIRED`이고, 화면은 이 403을 받으면 `/welcome`으로 보낸다.
- 결정 필요: 없음
- 규모: 5단계

## 1. 반려동물이 있는 회원은 기존대로 쓴다 (#790-R1)
접근 가능한 반려동물이 1마리 이상인 회원은 카테고리 목록과 글 목록·상세·쓰기·수정·삭제·첨부 사진을 지금처럼 쓴다.

#790-S1 정상: 소유와 가족 참여 [테스트]
- Given 회원 A는 반려동물 콩이를 소유한다
- Given 회원 B는 자기 반려동물이 없고, A의 콩이 가족에 참여했다
- When  A와 B가 각각 `GET /api/v1/posts?category=CARE`, `GET /api/v1/posts/1`, `POST /api/v1/posts`를 부른다
- Then  둘 다 목록·상세는 200, 쓰기는 201을 받는다
- When  A와 B가 글 1의 사진 10을 `GET`·`HEAD /api/v1/posts/1/attachments/10/content`와 `/thumbnail`로 부른다
- Then  네 요청 모두 200을 받는다

## 2. 로그인하지 않으면 401 (#790-R2)
로그인하지 않은 요청은 커뮤니티 글 API 전부에서 401이다.

#790-S2 비로그인 [테스트]
- Given 글 1이 있다
- When  쿠키 없이 `GET /api/v1/posts/categories`, `GET /api/v1/posts?category=CARE`, `GET /api/v1/posts?authorId=1`, `GET /api/v1/posts/1`, `GET /api/v1/posts/liked`, `GET /api/v1/posts/bookmarked`를 부른다
- Then  여섯 경로 모두 401과 `code: "UNAUTHORIZED"`를 받는다
- When  만료된 토큰이 든 쿠키로 같은 경로를 부른다
- Then  여섯 경로 모두 401을 받는다 (고침 #790: #21-S7·#21-S12는 만료 쿠키나 쿠키 없이도 200이었다) (고침 #944: 내가 누른 글 목록 두 경로 추가)

## 3. 반려동물이 없으면 403 (#790-R3)
로그인했지만 접근 가능한 반려동물이 없는 회원은 커뮤니티 글 API 전부에서 403과 전용 에러 코드를 받는다.

#790-S3 반려동물 없음 [테스트]
- Given 회원 C는 로그인했고, 소유한 반려동물도 참여한 가족도 없다
- When  C가 `GET /api/v1/posts/categories`, `GET /api/v1/posts?category=CARE`, `GET /api/v1/posts?authorId=1`, `GET /api/v1/posts/1`, `GET /api/v1/posts/liked`, `GET /api/v1/posts/bookmarked`, `POST /api/v1/posts`를 부른다
- Then  일곱 경로 모두 403과 `code: "PET_REQUIRED"`를 받는다
- Then  `POST`로 보낸 글은 `posts`에 저장되지 않는다 (고침 #944: 내가 누른 글 목록 두 경로 추가)
- When  C가 글 1의 사진 10을 `GET /api/v1/posts/1/attachments/10/content`와 `/thumbnail`로 부른다
- Then  둘 다 403과 `code: "PET_REQUIRED"`를 받고 파일 내용은 오지 않는다
- When  같은 두 경로를 `HEAD`로 부른다
- Then  둘 다 403을 받는다. HEAD 응답에는 본문이 없어 상태 코드만 본다

## 4. 접근을 잃으면 그다음 요청부터 403 (#790-R4)
반려동물 접근을 잃은 회원은 그 뒤 요청부터 403이다. 서버는 요청마다 다시 확인하고 결과를 기억하지 않는다.

#790-S4 접근 상실 [테스트]
- Given 회원 A는 반려동물 콩이 하나만 소유하고 `GET /api/v1/posts/1`에서 200을 받았다
- When  A가 콩이를 삭제한 뒤 `GET /api/v1/posts/1`을 부른다
- Then  403과 `code: "PET_REQUIRED"`를 받는다
- Given 회원 B는 A의 콩이 가족으로만 참여해 200을 받았다
- When  B가 가족에서 나간 뒤 같은 경로를 부른다
- Then  403과 `code: "PET_REQUIRED"`를 받는다

## 5. 관리자는 반려동물 없이도 볼 수 있다 (#790-R5)
`ADMIN` 회원은 반려동물이 없어도 커뮤니티 글 API를 쓴다.

#790-S5 관리자 [테스트]
- Given 관리자 D는 반려동물이 없다
- When  D가 `GET /api/v1/posts?category=CARE`와 `GET /api/v1/posts/1`을 부른다
- Then  둘 다 200을 받는다

## 6. 댓글도 같은 조건을 따른다 (#790-R6)
댓글 조회·쓰기·수정·삭제(#365)도 R2~R5와 같은 조건을 따른다. 댓글 서버 코드는 아직 없다. 그래서 이 계획 PR에서 [댓글 계획](post-comment.md)의 공개 조회 결정·#365-S4·공개 경로 지시를 함께 고치고, 테스트는 #365 구현 때 같은 조건으로 쓴다. 두 계획이 따로 병합돼 옛 공개 규칙으로 구현되는 일을 막기 위해서다.

#790-S6 댓글 [테스트: #365 구현의 `PostCommentScenarioTest`]
- Given 회원 C는 반려동물이 없고, 글 1에 댓글이 있다
- When  쿠키 없이 `GET /api/v1/posts/1/comments`를 부른다
- Then  401을 받는다
- When  C가 같은 경로를 부르거나 댓글을 쓴다
- Then  403과 `code: "PET_REQUIRED"`를 받고 댓글 행이 늘지 않는다

## 7. 화면은 403을 받으면 `/welcome`으로 보낸다 (#790-R7)
커뮤니티 화면이 서버에서 403 `PET_REQUIRED`를 받으면 반려동물 선택을 다시 확인하고, 0마리면 기존 진입 가드가 `/welcome`으로 보낸다. 주소를 직접 쳐서 들어와도 같다. 반려동물 403을 받았을 때 남은 아이를 다시 읽는 지금 방식(#626-S4·S5)과 같은 길을 쓴다. 화면이 주소를 바로 바꾸지 않는 것은, 반려동물 선택 상태가 "있음"으로 남은 채 `/welcome`에 가지 않게 하기 위해서다.

#790-S7 API 거절 [테스트]
- Given HTTP 세션으로 `/community`를 보고 있고, 선택된 아이는 콩이다
- Given 그사이 다른 기기에서 콩이를 삭제해 접근 가능한 아이가 0마리가 됐다
- When  커뮤니티 목록·상세·카테고리·더 불러오기·저장(`PostEditor`)·삭제(`PostDetail`) 중 하나가 403 `{"code":"PET_REQUIRED"}`를 받는다
- Then  화면은 오류 문구를 보이지 않고 반려동물 선택을 다시 확인한다(`selection.resolve()`)
- Then  콩이 확인이 403이고 남은 목록이 0마리라 선택 상태가 `empty`가 되고, 진입 가드가 `/welcome`으로 replace한다
- 오류 판단(`PET_REQUIRED`·`UNAUTHORIZED`·그 밖)은 새 테스트로, `resolve()` 뒤 0마리면 `empty`가 되는 흐름은 기존 `empty-pet-entry.test.ts`의 #626-S4가 확인한다

#790-S8 직접 주소 [테스트: `frontend/tests/empty-pet-entry.test.ts` #626-S3]
- Given 접근 가능한 반려동물이 없는 HTTP 회원이다
- When  주소창에 `/community`를 쳐서 들어온다
- Then  앱 진입 가드가 `/welcome`으로 보낸다. 이 동작은 이미 있는 진입 가드 테스트가 확인한다

## 범위 밖
- 숨김 글을 관리자에게 보여 주는 일: 관리자의 신고 확인은 report 도메인이 community의 신고용 입력 포트를 직접 부른다. 이번 이슈는 그 포트를 막지 않는다.
- 프론트의 관리자 커뮤니티 화면: 반려동물이 없는 관리자는 지금처럼 앱 진입 가드가 `/welcome`으로 보낸다. 관리자가 앱 화면으로 커뮤니티를 볼 일이 생기면 따로 연다.
- 신고 접수 API(report 도메인 경로): 반려동물이 없는 회원은 글을 볼 수 없어 신고할 글 id를 얻기 어렵다. 신고 경로까지 막을지는 report 쪽에서 따로 정한다.
- 개인정보 안내에 댓글 공개 범위를 반영하는 일: #782에서 이 이슈 구현이 끝난 뒤 한다.

## 작업 순서
1. 접근 규칙과 403 응답 — S3·S5의 서비스 흐름
   - community 출력 포트 2개를 둔다. `CheckAccessiblePetPort`는 `community/adapter/out/pet/CommunityPetAccessAdapter`가 pet의 `ListAccessiblePetsUseCase`를 불러 구현한다. `CheckCommunityAdminPort`는 `community/adapter/out/member/CommunityAdminAdapter`가 member의 `GetMemberUseCase`를 불러 구현한다. 두 어댑터는 기존 `PostAuthorAdapter`·`PetOwnershipAdapter`처럼 상대 도메인의 `port/in`만 import한다.
   - `community/application/service/CommunityAccess`가 "관리자이거나 접근 가능한 반려동물이 1마리 이상"을 확인하고, 아니면 `PetRequiredException`을 던진다. 이 예외는 `community/application/exception`에 두고 `PermissionDeniedException`을 상속한다.
   - 카테고리 목록·글 목록·작성자 목록·상세·쓰기·수정·삭제·첨부 파일 서비스가 먼저 `CommunityAccess`를 부른다. 첨부 파일은 지금 `GetPostAttachmentUseCase.get(postId, assetId, thumbnail)`가 요청 회원을 받지 않는다. `GetPostAttachmentQuery(memberId, postId, assetId, thumbnail)`로 바꾸고, `PostAttachmentController`의 원본·썸네일 메서드가 이미 받는 `@LoginMember`를 담아 넘긴다. HEAD는 같은 GET 메서드가 처리하므로 같은 확인을 지난다. 글 목록·상세·작성자 목록 Query에 `memberId`를 더한다. 카테고리 목록은 지금 입력 없는 `list()`라서 `ListPostCategoriesQuery(memberId)`를 새로 만든다. 컨트롤러는 `@LoginMember`로 받아 담는다.
   - `ErrorCode.PET_REQUIRED`를 더한다. `community/adapter/in/web/CommunityExceptionHandler`가 `PetRequiredException`을 403 `PET_REQUIRED`로 바꾼다. member의 `LocationConsentRequiredException` → `LOCATION_CONSENT_REQUIRED`와 같은 방식이다.
   - 파일: `community/application/{port/out,service,exception}/*`, `community/adapter/out/{pet,member}/*`, `community/adapter/in/web/{PostController,PostAttachmentController,CommunityExceptionHandler}.java`, `global/error/ErrorCode.java`
   - 확인: `./gradlew -q compileJava compileTestJava --offline`
2. 공개 경로 닫기 — S2
   - `PublicEndpoints.PUBLIC_READ`에서 카테고리 목록을 포함한 커뮤니티 GET을 모두 빼고, `CookieBearerTokenResolver`가 그 경로에서 토큰을 건너뛰던 분기를 지운다.
   - 파일: `global/security/{PublicEndpoints,CookieBearerTokenResolver}.java`, `docs/member/README.md`(공개 경로 표에서 커뮤니티 줄을 빼고, 에러 코드 표에 403 `PET_REQUIRED`를 더한다)
   - 확인: `./gradlew -q compileJava --offline`
3. 시나리오 테스트 — S1~S5 (S6은 #365 구현의 댓글 시나리오 테스트)
   - 새 `community/CommunityAccessScenarioTest`에 `@DisplayName("#790-S1 …")`부터 S5까지 쓴다. S1·S3의 첨부 원본·썸네일 GET·HEAD도 여기서 본다.
   - 기존 `PostScenarioTest`, `AuthorPostsScenarioTest`, `PostAttachmentScenarioTest`가 쿠키 없이 부르던 목록·상세는, 반려동물이 있는 회원으로 로그인해 부르게 바꾼다. #21-S7의 비로그인 200 단언은 지우고 S2가 대신한다.
   - 확인: `./gradlew test --tests 'com.pawmento.community.*ScenarioTest'` (Docker가 필요하면 원격 도커에서 바꾼 클래스만)
4. 화면의 403 처리 — S7
   - 오류를 가르는 함수 `communityFailure(cause, { toLogin, recheckPet, showError })`를 `usePosts.ts`에 둔다. `UNAUTHORIZED`면 `toLogin`, `PET_REQUIRED`면 `recheckPet`만 부르고 오류 문구를 두지 않는다. 그 밖이면 `showError`를 부른다.
   - 이 함수를 쓰는 곳은 `catch`가 있는 모든 호출부다. 목록·카테고리·더 불러오기·상세는 `usePosts.ts`의 훅에 있다. 저장은 `PostEditor.tsx`, 삭제는 `PostDetail.tsx`의 `remove`에 있다. `usePostActions`에는 `catch`가 없어 고치지 않는다. 409 등 기존 화면 문구는 `showError` 안에 그대로 둔다.
   - `recheckPet`은 `useOptionalSelectedPetContext()?.resolve()`다. 데모 세션에는 선택 컨텍스트가 없고 서버도 부르지 않으므로 그대로다.
   - 공통 `onError`(`composition.ts`)는 고치지 않는다. `PET_REQUIRED`는 커뮤니티 API만 돌려준다.
   - 파일: `frontend/features/community/hooks/usePosts.ts`, `frontend/features/community/components/{PostEditor,PostDetail}.tsx`, 테스트 `frontend/tests/community-access.test.ts`(`test("#790-S7 …")`: 세 갈래 각각 맞는 콜백만 불리는지)
   - 저장·삭제가 이 함수를 거치는지는 `rg -n "communityFailure" frontend/features/community`로 호출부 6곳(목록·카테고리·더 불러오기·상세·저장·삭제)을 확인한다
   - 확인: `cd frontend && npx tsc --noEmit && npm run lint && node --experimental-strip-types --test tests/community-access.test.ts tests/empty-pet-entry.test.ts`
5. 문서 고침
   - [post.md](post.md)의 #21-S7·#21-S12와 "누구나"로 쓴 목록·상세·카테고리 목록 설명 끝에 `(고침 #790: 반려동물 보유 회원만)`을 붙인다.
   - [post-screen.md](post-screen.md) 범위 밖의 "백엔드 GET은 공개지만" 줄에 `(고침 #790: 백엔드도 로그인과 반려동물을 요구)`를 붙인다.
   - 확인: 고친 문서의 경로·코드 이름이 1~4단계의 코드와 맞는지 `grep`으로 대조한다.

## 정한 것
- 카테고리 목록(`GET /api/v1/posts/categories`)도 같은 조건으로 막는다. 개인정보는 없지만 커뮤니티 경로 전체가 한 규칙을 따르고 `PublicEndpoints`에 커뮤니티 예외가 남지 않는다. (#790)
- 관리자는 반려동물이 없어도 커뮤니티 글을 모두 볼 수 있다. (#790)
- 반려동물이 없는 회원은 403과 전용 에러 코드 `PET_REQUIRED`를 받는다. 일반 `FORBIDDEN`과 구분해야 화면이 `/welcome`으로 보낼지 판단할 수 있다. (#790)
- 소유 또는 가족 참여 반려동물이 1마리 이상이면 통과한다. 반려동물의 추모 모드 여부는 보지 않는다. (#790)
- 반려동물 확인은 community가 pet의 입력 포트를 부르는 출력 어댑터로 한다. 이유는 다음과 같다. [구조 문서](../backend-architecture.md#의존-규칙)는 "다른 도메인의 기능이 필요하면 그 도메인의 `port/in`을 부른다"고 정했다. `global`에는 특정 도메인 코드를 두지 않는다. 그래서 보안 필터나 `global` 인터셉터에서 pet을 부르지 않는다. 같은 방식의 선례로 `community.adapter.out.member.PostAuthorAdapter`와 `member.adapter.out.pet.PetOwnershipAdapter`가 있다. (#790)

## 가정
- pet에 새 입력 포트를 만들지 않고 `ListAccessiblePetsUseCase`의 결과가 비었는지로 판단한다. 요청마다 조회가 몇 번 늘지만 커뮤니티 요청 양에서는 문제가 되지 않는다고 본다. 느리면 pet에 `HasAccessiblePetUseCase`를 더한다.
- 관리자 판별은 JWT의 역할이 아니라 member의 현재 역할(`GetMemberUseCase`)로 한다. `QuestionAdminAccessAdapter`와 같은 방식이다.
- 관리자는 읽기뿐 아니라 쓰기·수정·삭제도 같은 문을 통과한다. 남의 글을 고칠 수 없는 작성자 규칙(#21-S10)은 그대로다.
- 커뮤니티가 `PET_REQUIRED`를 받았는데 다시 확인한 아이가 여전히 접근 가능하면(서버 판단 사이의 경합) 이동하지 않고 화면을 그대로 둔다. 다음 요청이 다시 판단한다.
- 숨김 글·지운 글이 보이는 규칙은 바꾸지 않는다. 확인 순서는 "로그인(401) → 반려동물(403) → 글 존재(404)"다. 그래서 반려동물이 없는 회원은 없는 글에도 404가 아니라 403을 받는다.
- 다른 도메인이 부르는 community 입력 포트에는 이 확인을 넣지 않는다. report의 `GetPostForReportUseCase`·`ListPostStatesUseCase`, member 하드 삭제의 `PurgeMemberPostsUseCase`, media 참조 확인의 `HasPostAttachmentUseCase`가 여기에 든다. 이 포트들은 회원 id를 받지 않고, 커뮤니티 화면의 조회 경로도 아니다.

## 참고
- 지금 커뮤니티 글 GET은 `PublicEndpoints.java`의 `PUBLIC_READ`에서 `permitAll()`로 열려 있다. `CookieBearerTokenResolver`는 이 경로에서 쿠키 토큰을 읽지 않아 만료 쿠키에도 200이 난다. 비로그인 401은 `SecurityErrorResponder.commence()`가 `UNAUTHORIZED`로 쓴다.
- 소유와 가족 참여를 합친 서버 조회는 pet의 `AccessiblePetsService`(`ListAccessiblePetsUseCase`)에 있고, 0마리면 빈 목록을 돌려준다.
- 프론트 앱 진입 가드(`AuthenticatedLayout`의 `HttpExperience`와 `emptyPetEntry`)는 반려동물 선택 상태가 `empty`이거나, 접근 상실 뒤 다시 읽은 목록이 0마리일 때 `/welcome`으로 replace한다. `selection.resolve()`는 선택된 아이를 다시 확인하고, 403이면 계정 선택과 접근 가능 목록을 다시 읽어 0마리면 `empty`로 바꾼다(`serverPetSelection.ts`의 `resolve`·`restore`).
- 커뮤니티 훅(`usePosts.ts`)은 지금 401만 로그인 화면으로 보내고, 403은 화면 오류 문구로 보인다. 공통 HTTP 클라이언트의 `onError`는 `CONSENT_REQUIRED`만 처리한다.
- `PostController`에는 `/posts/me` 경로가 없다. 내 글은 `GET /posts?authorId=`로 본다.
- 의존 규칙 테스트 `HexagonalArchitectureTest`는 member·pet·postcard·family·garden·media·diary·question에만 적용되고 community는 대상이 아니다.
