# 커뮤니티 글 상세·작성·수정·신고 디자인

관련 이슈: [#1091](https://github.com/likelion-backendschool-9th/pawmento/issues/1091). 서브 이슈는 [#1092](https://github.com/likelion-backendschool-9th/pawmento/issues/1092)(상세), [#1093](https://github.com/likelion-backendschool-9th/pawmento/issues/1093)(작성·수정), [#1094](https://github.com/likelion-backendschool-9th/pawmento/issues/1094)(사진), [#1095](https://github.com/likelion-backendschool-9th/pawmento/issues/1095)(신고)이다.

## 한눈에

- 끝나면: 글 상세가 제목, 작성자, 본문, 사진, 반응, 댓글 순으로 보인다. 작성자 옆에 32px 원형 프로필이 있고, 남의 글에는 신고, 내 글에는 수정·삭제가 같은 자리에 있다. 작성·수정 화면은 입력 상태에 따라 등록·저장이 켜지고, 사진은 드래그로 순서를 바꾸며 첫 사진에 '대표'가 붙는다. 상세 사진은 4:3 영역에서 잘리지 않고 한 장씩 넘어가며, 누르면 크게 보기 창이 열린다. 신고 창은 확정안 모양으로 바뀌고 기존 신고 API를 그대로 쓴다.
- 결정 필요: 없음. 작성자 프로필 사진 출처와 기본 아이콘 기준은 `정한 것`에 적었다.
- 선행 조건: 목록 디자인과 조회수(#1032)가 병합되어 있다. 상세(#1092)는 회원 프로필 사진([#1096](https://github.com/likelion-backendschool-9th/pawmento/issues/1096))의 서버 PR(사진 주소와 사진 보기 API)이 병합된 뒤 시작한다. #1096의 화면 PR은 기다리지 않는다.
- 규모: 4단계, 서브 이슈 하나에 PR 하나. #1096이 필요 없는 작성·수정(#1093), 사진(#1094), 신고(#1095)를 먼저 한다.

## 1. 글 상세 A안과 내 글 관리 (#1091-R1, #1092)

회원이 글 상세에서 제목과 본문, 작성자 프로필, 게시글 반응과 댓글을 읽고, 작성자 여부에 따라 신고 또는 수정·삭제를 이용한다.

#1091-S1 상세 읽기와 작성자별 버튼 [직접]

- Given 회원 A가 로그인했고, 회원 B가 반려 생활에 사진 2장과 댓글 3개가 있는 글을 썼다. 그 글의 좋아요는 5, 조회수는 12다
- When A가 390px 화면에서 B의 글 상세를 연다
- Then 맨 위에 "반려 생활 목록" 링크가 있고, 그 아래로 제목, 작성자 행, 본문, 사진, 반응 줄, 댓글 영역 순서로 보인다. 제목 위의 카테고리 배지는 없다. 제목·작성자 행과 본문 사이에 구분선과 여백이 있다
- Then 제목은 25px, 본문은 16px, 작성일은 11px이다
- Then 작성자 행과 각 댓글의 닉네임 옆에 32px 원형 프로필이 있다. B가 #1096에서 등록한 프로필 사진이 보인다
- Then 작성자 행 오른쪽에 신고 버튼이 있다. 신고·수정·삭제 버튼은 보이는 높이 30px, 누를 수 있는 영역 44px이고, 작성자 행 높이는 시안과 같다
- Then 반응 줄 한 줄에 하트 아이콘과 5, 눈 아이콘과 12, 북마크 아이콘이 있다. 화면 읽기 프로그램은 좋아요를 "좋아요 5개", 조회수를 "조회수 12"로 읽는다. 댓글 영역 제목에 댓글 수 3이 보인다
- When B가 같은 글을 연다
- Then 신고 버튼 자리에 수정·삭제 버튼이 있다
- When B가 수정을 누른다
- Then 수정 화면이 기존 내용으로 열린다
- When B가 상세로 돌아와 삭제를 누른다
- Then 화면 안의 확인 창에 "게시글을 삭제할까요?"와 "삭제한 게시글은 되돌릴 수 없어요.", 취소·삭제 버튼이 보인다
- When 삭제를 누른다
- Then 기존 삭제 흐름대로 글이 지워지고 반려 생활 목록으로 이동한다. 취소를 누르면 창만 닫힌다
- When 다른 글에서 상단의 "반려 생활 목록" 링크를 누른다
- Then 그 글의 카테고리 목록으로 이동하고, 브라우저 뒤로 가기는 [#1032-S10](post-list-design.md)대로 목록 위치를 복원한다

#1091-S5 상세 응답의 조회수 [테스트]

- Given 글 1의 조회수가 12다
- When 회원이 `GET /api/v1/posts/1`을 부른다
- Then 응답의 `viewCount`는 12다
- Then 값은 목록 응답의 `viewCount`와 같은 집계에서 온다

#1091-S6 기본 아이콘을 보이는 경우 [직접]

- Given 회원 C가 글과 댓글을 쓰고 탈퇴했다(보관 중)
- When 회원 A가 그 글 상세를 연다
- Then 글과 댓글의 작성자는 "탈퇴한 회원입니다"이고 기본 아이콘이 보인다. 작성자 링크가 없다
- Then 작성자 행 오른쪽에는 신고 버튼이 있다
- Given 회원 D는 프로필 사진을 등록하지 않았고, 회원 E의 사진 주소는 불러오다 실패한다
- When A가 D와 E의 글을 연다
- Then 둘 다 기본 아이콘이 보이고, 깨진 이미지나 이름 첫 글자는 보이지 않는다

#1091-S10 상세·댓글 응답의 작성자 사진 [테스트]

- Given 회원 B는 #1096에서 프로필 사진을 등록했고, 회원 D는 등록하지 않았다
- Given 회원 C는 프로필 사진을 등록한 뒤 탈퇴했다(보관 중)
- When 회원 A가 세 사람의 글 상세와 댓글 목록을 부른다
- Then B의 글·댓글에는 #1096이 주는 사진 주소가 있다
- Then D와 C의 글·댓글은 사진 주소가 `null`이다. C의 사진은 저장되어 있어도 응답에 나가지 않는다
- When C가 복구한 뒤 같은 요청을 부른다
- Then C의 글·댓글에 원래 사진 주소가 있다

## 2. 작성·수정 화면 (#1091-R2, #1093)

회원이 목록에서 글을 작성하거나 내 글을 수정하며, 입력 상태에 맞게 등록 또는 저장한다.

#1091-S2 작성과 수정 화면 [직접]

- Given 회원 A가 `/community?category=CARE`에 있다
- When 글 쓰기를 누른다
- Then 상단 왼쪽에 상세와 같은 모양의 "건강·돌봄 목록" 링크, 오른쪽에 등록 버튼이 있다. 등록은 옅은 배경의 비활성이다
- Then 카테고리 줄에 "카테고리 건강·돌봄"이 보이고 화면의 색과 너비에 맞는다. 제목과 본문 사이에 구분선이 있다
- When 카테고리 줄을 누른다
- Then 다섯 카테고리가 펼쳐지고 건강·돌봄에 체크 표시가 있다. 하나를 고르거나 Esc를 누르면 닫히고 초점이 카테고리 줄로 돌아온다
- When 제목 칸을 누른다
- Then 안내 문구와 입력 테두리 없이 커서가 보인다
- When 제목을 입력하고 Enter를 누른다
- Then 제목에 줄바꿈이 들어가지 않고 초점이 본문으로 옮겨진다
- When 본문을 1234자 입력한다
- Then 본문 오른쪽 아래에 `1,234 / 5,000`이 보이고, 등록이 올리브색으로 켜진다. 버튼은 보이는 높이 32px, 누를 수 있는 영역 44px이다
- When 등록을 누른다
- Then 글이 저장되고 새 글 상세로 이동한다
- When 뒤로 가기를 누른다(저장하지 않은 작성 화면에서)
- Then 목록으로 돌아간다
- Given A가 쓴 글의 수정 화면을 열었다
- Then 기존 카테고리, 제목, 본문, 사진이 들어 있고 저장이 꺼져 있다
- When 본문 한 글자를 고친다
- Then 저장이 켜진다
- When 상단의 "게시글 상세" 링크를 누른다
- Then 원래 글 상세로 돌아간다

#1091-S7 등록·저장 활성 조건 [테스트]

- Given 작성 화면이다
- Then 제목만 있거나 본문만 있거나 공백만 있으면 등록이 꺼진다. 둘 다 공백 아닌 글자가 있으면 켜진다
- Given 수정 화면이 카테고리 `LIFE`, 제목 "산책", 본문 "오늘", 사진 [p1, p2]로 열렸다
- Then 아무것도 바꾸지 않으면 저장이 꺼진다
- Then 카테고리, 제목, 본문 중 하나만 바뀌어도 저장이 켜진다
- Then 사진이 [p2, p1]로 바뀌거나, p2를 빼거나, p2를 다른 사진으로 바꾸거나, 새 사진을 더하면 저장이 켜진다
- Then 본문 끝에 공백만 더해 "오늘 "이 되면 꺼진 채다. 제목·본문은 앞뒤 공백을 지운 값으로 비교한다
- Then 본문을 "오늘은"으로 바꾸었다가 "오늘"로 되돌리면 다시 꺼진다
- Then 바뀌었어도 제목이나 본문이 비었으면 꺼진다
- Then 사진을 준비·업로드 중이거나 실패한 사진이 남아 있으면 등록·저장 모두 꺼진다(기존 조건)

## 3. 사진 첨부와 상세 슬라이드 (#1091-R3, #1094)

회원이 글 작성·수정에서 사진을 추가하고 순서를 바꾸며, 상세에서는 잘리지 않은 사진을 한 장씩 넘겨 본다.

#1091-S3 사진 추가·순서 바꾸기와 상세 슬라이드 [직접]

- Given 회원 A가 작성 화면에 있다
- Then 화면 아래에 배경과 테두리가 있는 카메라 버튼과 `0/5`가 보이고, 첨부 사진 영역은 없다. 화면 읽기 프로그램은 버튼을 '사진 추가'로 읽는다
- When 세로 사진 p1을 추가한다
- Then `1/5`가 보이고 p1에 '대표'가 붙는다. '드래그로 순서 변경'은 보이지 않는다
- When 가로 사진 p2, 정사각형 사진 p3을 차례로 추가한다
- Then `3/5`가 보이고 '첨부 사진'의 정사각형 미리보기에 p1, p2, p3 순서로 있다. '드래그로 순서 변경'이 보인다
- When p3을 맨 앞으로 드래그한다
- Then p3에 '대표'가 붙고 p1의 표시는 사라진다
- When p1 미리보기에 초점을 두고 오른쪽 화살표 키를 누른다
- Then p1과 p2의 자리가 바뀌고, 화면 읽기 프로그램이 "p1, 3번째로 이동했어요."를 읽는다
- When p2 미리보기를 누르고 사진 p4를 고른다
- Then p2 자리에 p4가 들어가고 순서와 장수는 그대로다
- When p3의 삭제 버튼을 누른다
- Then 순서는 p4, p1이 되고 p4에 '대표'가 붙는다. "사진을 삭제했어요."와 되돌리기 버튼이 보인다
- When 되돌리기를 누른다
- Then p3이 원래 자리로 돌아온다
- When p3을 다시 지운다
- Then 순서는 p4, p1이고 p4에 '대표'가 붙는다
- When 글을 등록하고 목록으로 간다
- Then 그 글의 썸네일은 p4다
- When 상세를 연다
- Then 본문 아래 4:3 영역에 p4가 잘리거나 늘어나지 않고 보이며, 아래 점 2개 중 첫 번째가 길게 켜져 있다
- When 사진을 손가락으로 밀거나 마우스로 끈다
- Then p1이 보이고 두 번째 점이 켜진다
- When 사진 목록에 초점을 두고 왼쪽 화살표 키를 누른다
- Then p4로 돌아가고, 화면 읽기 프로그램이 "2장 중 1번째 사진"을 읽는다. 상세 슬라이드에는 이전·다음 버튼이 없다

#1091-S11 상세 사진 크게 보기 [직접]

- Given 회원 A가 사진 p4(세로), p1(가로)이 있는 글 상세에서 p1을 보고 있다
- When p1을 누른다
- Then 화면 위에 어두운 배경과 함께 크게 보기 창이 열리고 p1 전체가 잘리지 않고 화면 높이 안에 보인다
- Then 화면 읽기 프로그램은 상세의 사진을 "2번째 사진 크게 보기" 버튼으로, 열린 창을 "첨부 사진 크게 보기"로 읽는다. 글 사진에는 따로 입력한 대체 텍스트가 없어 순서로 이름을 붙인다
- When 창 오른쪽 위의 닫기 버튼을 누르거나 Esc를 누른다
- Then 창이 닫히고 상세의 p1이 그대로 보인다
- When 키보드로 p1에 초점을 두고 Enter를 누른다
- Then 같은 창이 열린다
- When 마우스로 p1을 끌어 p4로 넘긴다
- Then 창은 열리지 않고 p4가 보인다

#1091-S8 사진 순서와 대표 [테스트]

- Given 사진 [p1, p2, p3]이 있다
- When p3을 0번 자리로 옮긴다
- Then 순서는 [p3, p1, p2]이고 대표는 p3이다
- When 대표 p3을 지운다
- Then 순서는 [p1, p2]이고 대표는 p1이다
- When 저장한다
- Then `attachmentIds`는 [p1, p2]의 순서다. 서버 저장 순서와 목록 썸네일은 기존 [#605-S5](post-photo-screen.md)·#605-S8을 따른다

## 4. 게시글 신고 확정안 (#1091-R4, #1095)

회원이 다른 사람이 쓴 글을 열어 확정된 게시글 신고 창에서 신고 사유를 선택해 접수한다.

#1091-S4 신고 창 [직접]

- Given 회원 A가 회원 B의 글 "첫 바다 여행" 상세에 있다
- When 작성자 행의 신고 버튼을 누른다
- Then '게시글 신고' 창에 "첫 바다 여행"과 사유 목록(광고·홍보, 욕설·비방, 학대·불쾌한 내용, 잘못된 건강·돌봄 정보, 개인정보 노출, 기타)이 보인다. 하나만 고를 수 있다
- Then 상세 사유 입력란에 "(선택)"과 `0/200`이 보이고, 취소·신고 접수 버튼은 보이는 높이 32px, 누를 수 있는 영역 44px이다. 신고 접수는 꺼져 있다
- When 광고·홍보를 고른다
- Then 신고 접수가 켜진다
- When 기타로 바꾼다
- Then 상세 사유 표시가 "(필수)"로 바뀌고, 입력하기 전까지 신고 접수가 꺼진다
- When 상세 사유를 입력하고 접수한다
- Then 창이 닫히고 "신고를 접수했어요."가 보인다
- 이미 신고한 글, 지워진 글, 실패 뒤 입력 유지는 기존 [#600-S3·S4·S6](post-report-screen.md)대로다

#1091-S9 신고 접수 활성 조건 [테스트]

- Then 사유를 고르지 않으면 꺼진다
- Then `OTHER`가 아닌 사유는 상세 사유가 비어도 켜진다
- Then `OTHER`는 상세 사유가 공백뿐이면 꺼지고, 공백 아닌 글자가 있으면 켜진다
- Then 접수 중이면 꺼진다
- 요청 본문과 200자 규칙은 기존 [#600-S2](post-report-screen.md)가 확인한다

## 범위 밖

- 회원 프로필 사진 업로드·저장·사진 보기 API. #1096이 맡는다.
- 수정 요청에 편집 시작 버전을 보내 덮어쓰기를 막는 것([#260](https://github.com/likelion-backendschool-9th/pawmento/issues/260)).
- 댓글 작성·수정·삭제 동작. 이번에는 댓글 작성자 프로필 표시만 바꾼다.
- 브라우저 데모 계정의 상세·작성 화면(`PostDetail`의 데모 분기, `PostEditor`). 서버 화면만 바꾼다.
- `PhotoAttachmentCarousel`의 편집 모드(작성 화면과 첨부 공통 `MediaAttachments`가 쓴다). 이번에는 읽기 전용 모드만 바꾼다.

## 작업 순서

1. 작성·수정 화면 (#1093) — #1091-S2, #1091-S7, [#104-S8](post-screen.md)·[#605-S11](post-photo-screen.md) 저장 실패 뒤 입력·사진 유지 다시 확인
   - 파일: `components/PostEditor.tsx`·`PostEditor.module.css`, 활성 조건 함수(`utils/postDraft.ts` 또는 새 `utils/postEditorState.ts`), `tests/community-post-editor.test.ts`(새 파일)
   - 확인: `cd frontend && node --experimental-strip-types --test tests/community-post-editor.test.ts`
2. 사진 첨부와 상세 슬라이드 (#1094) — #1091-S3, #1091-S8, #1091-S11
   - 파일: `hooks/usePostPhotos.ts`, `utils/postPhotos.ts`, `PostEditor.tsx`의 사진 영역, `components/PhotoAttachmentCarousel.tsx`·`.module.css`의 읽기 전용 모드(사진 맞춤, 마우스 끌기, 점 표시, 크게 보기), `PostDetail.tsx`의 사진 위치와 크게 보기 창, `tests/community-post-photos.test.ts`
   - 확인: `cd frontend && node --experimental-strip-types --test tests/community-post-photos.test.ts`
3. 신고 확정안 (#1095) — #1091-S4, #1091-S9
   - 파일: `features/report/components/PostReportDialog.tsx`와 스타일, 활성 조건 함수, `tests/post-report.test.ts`
   - 확인: `cd frontend && node --experimental-strip-types --test tests/post-report.test.ts`
4. 상세 A안, 작성자 프로필, 조회수 응답 (#1092) — #1091-S1, #1091-S5, #1091-S6, #1091-S10. #1096의 서버 PR이 병합된 뒤 시작한다
   - 파일: 백엔드 `community/application/port/in/PostResult.java`, `community/application/service/GetPostService.java`, 댓글 응답(`CommentResult`·`CommentResponse`), 작성자 조회 포트(`LoadPostAuthorsPort`·`PostAuthorAdapter`), `community/adapter/in/web/PostResponse.java`, 기존 글 시나리오 테스트. 프론트 `features/community/api/postApi.ts`, `components/PostDetail.tsx`·`PostDetail.module.css`, `ServerPostComments.tsx`, 작성자 프로필 공통 컴포넌트(새 파일)
   - 확인: 백엔드는 바꾼 테스트 클래스만 원격 Docker에서, 프론트는 `cd frontend && npm run lint && npx tsc --noEmit`과 바꾼 테스트 파일

## 브랜치·커밋

- 계획: `docs/#1091-community-post-design-plan`, `Docs: 커뮤니티 글 상세·작성·수정·신고 디자인 계획 (#1091)`
- 구현: 서브 이슈 번호로 브랜치를 만든다(`feature/#1092-…` 등). 커밋은 `Feat: … (#1092)` 형식이다.

## 정한 것

- 작성자 프로필 사진은 회원 프로필 사진([#1096](https://github.com/likelion-backendschool-9th/pawmento/issues/1096))을 쓴다. #1096이 끝나면 글 상세와 댓글 응답에 작성자 사진 주소를 더한다. 그 전에는 #1096이 필요 없는 단계부터 한다.
- 기본 아이콘은 세 경우에만 보인다: 프로필 사진을 등록하지 않은 회원, 탈퇴 대기·삭제된 회원(`authorId`가 `null`), 사진을 불러오지 못한 경우. 이때 깨진 이미지나 이름 첫 글자는 보이지 않는다.

## 가정

- 상세의 신고·수정·삭제 버튼은 바깥 버튼을 44px로 두고 30px 테두리 상자를 안에 그린다. 위아래 바깥 여백을 -7px씩 주어 작성자 행이 시안의 높이(약 37px)를 유지한다. 시안 CSS는 이 버튼의 누르는 영역이 30px였다.
- 상세 작성자 닉네임은 지금처럼 작성자 피드로 가는 링크로 둔다. 시안에는 링크가 없지만 #1096이 커뮤니티 이름을 눌러 피드로 가는 흐름을 쓴다. 탈퇴 대기 작성자는 링크가 없다(#859).
- 사진 형식·용량 안내 문구는 지금 문구(`postPhotos.ts`)를 그대로 쓴다. 시안의 문구는 미리보기용이다.
- 크게 보기 창은 누른 사진 한 장만 보이고, 창 안에서 다른 사진으로 넘기지 않는다. 시안과 같다.
- 사진 단계(#1094)는 상세(#1092)보다 먼저 하므로, 상세 사진 슬라이드를 본문 아래로 옮기는 것과 크게 보기 창까지 #1094에서 한다.
- 작성자 사진 주소는 #1096의 사진 보기 API 주소를 그대로 쓴다. 그 API는 커뮤니티를 쓸 수 있는 회원만 열 수 있어 글·댓글 접근 규칙과 같다.
- 디자인 기준은 확정 시안의 로컬 미리보기(`/community-detail-preview/reading`, `reading-mine`, `reading-write`, `reading-edit`, `reading-report`)다. 이슈 본문과 다르면 시안을 따른다. 시안 페이지는 저장소에 넣지 않는다.
- 이슈 #1094의 '큰 사진 미리보기'는 시안대로 정사각형 미리보기 줄로 만든다.
- 상세의 조회수는 상세 응답의 값을 그대로 보인다. 이번 열람으로 오른 수는 다시 열 때 보인다. 열람 등록은 8시간 기준이라 매번 오르지 않기 때문이다.
- 작성자가 숨긴 글을 열 때의 숨김 안내 화면(`HiddenPostNotice`)은 지금 모양과 삭제 버튼을 유지한다. 반응·조회수도 보이지 않는다.
- 수정 화면의 변경 판단은 제목·본문의 앞뒤 공백을 지운 값으로 비교한다. 사진은 id 목록의 순서까지 비교한다.
- 작성 화면에서 저장하지 않고 뒤로 갈 때 확인 창은 띄우지 않는다. 지금 동작과 같다.
- 신고 사유 순서와 문구, 200자 한도는 바꾸지 않는다.
- 작성자 프로필 컴포넌트는 커뮤니티 안에 두고, 피드의 `FeedScreen.Avatar`는 이번에 바꾸지 않는다.

## 참고

- 글 상세 `PostResponse`와 댓글 `CommentResponse`의 작성자 필드는 `authorId`, `authorNickname`, `authorTag`뿐이다. 탈퇴 대기·삭제 회원이면 각각 `null`, "탈퇴한 회원입니다", `null`이다(#859). `backend/.../community/adapter/in/web/PostResponse.java`, `CommentResponse.java`
- 이 계획을 쓸 때 회원 엔티티에는 프로필 사진 필드가 없다(#1096이 더한다). `GET /api/v1/members/profile`은 회원 번호·닉네임·태그만 준다. `member/adapter/out/persistence/MemberJpaEntity.java`, `member/adapter/in/web/MemberProfileResponse.java`
- 피드의 32px 원형 프로필(`FeedScreen.Avatar`)은 사진이 없으면 이름 첫 글자를 보인다. 사진은 데모 계정이 고른 파일의 데이터 URL이고 서버에 저장하지 않는다. `features/mypage/components/FeedScreen.tsx`, `FeedProfileEditor.tsx`
- 상세 응답에는 `viewCount`가 없고 목록 응답(`PostPageResponse`)에만 있다.
- 사진은 최대 5장이고 `attachmentIds` 배열 순서가 `post_attachment.sort_order`(0부터)로 저장된다. 목록 썸네일은 `sort_order = 0`인 사진이다(#605).
- `PhotoAttachmentCarousel`의 읽기 전용 모드(`readOnly`)는 글 상세만 쓴다. 편집 모드는 글 작성 화면과 첨부 공통 `MediaAttachments`가 쓴다.
- 신고 사유 값은 `SPAM`, `ABUSE`, `HARMFUL`, `MISINFO`, `PRIVACY`, `OTHER`이고 `OTHER`만 상세 사유가 필수다(#600). 신고 창은 네이티브 `<dialog>`다.
