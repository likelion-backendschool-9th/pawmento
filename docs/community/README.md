# community

커뮤니티(반려 생활·돌봄·장례·추모 경험 나누기)에서 정한 것, 데이터 구조, 아직 정하지 않은 것을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#21](https://github.com/likelion-backendschool-9th/pawmento/issues/21) | 글 작성·조회·수정·삭제 API | [post.md](post.md) |
| [#104](https://github.com/likelion-backendschool-9th/pawmento/issues/104) | 커뮤니티 화면을 글 API에 연결 | [post-screen.md](post-screen.md) |
| [#1032](https://github.com/likelion-backendschool-9th/pawmento/issues/1032) | 커뮤니티 목록 디자인과 게시글 조회수 | [post-list-design.md](post-list-design.md) |
| [#1091](https://github.com/likelion-backendschool-9th/pawmento/issues/1091) | 글 상세·작성·수정·신고 디자인 적용 | [post-detail-design.md](post-detail-design.md) |
| [#605](https://github.com/likelion-backendschool-9th/pawmento/issues/605) | 글쓰기 사진 첨부와 목록·상세 사진 표시 | [post-photo-screen.md](post-photo-screen.md) |
| [#112](https://github.com/likelion-backendschool-9th/pawmento/issues/112) | 게시글 신고 접수와 운영 목록 | [report/post-report.md](../report/post-report.md) |
| [#600](https://github.com/likelion-backendschool-9th/pawmento/issues/600) | 글 상세에서 게시글 신고하기 | [post-report-screen.md](post-report-screen.md) |
| [#365](https://github.com/likelion-backendschool-9th/pawmento/issues/365) | 글 댓글 작성·조회·수정·삭제 | [post-comment.md](post-comment.md) |
| [#790](https://github.com/likelion-backendschool-9th/pawmento/issues/790) | 글·댓글 접근을 로그인과 반려동물 보유 회원으로 제한 | [access.md](access.md) |
| [#859](https://github.com/likelion-backendschool-9th/pawmento/issues/859) | 탈퇴 대기 작성자의 회원 번호를 글·댓글 응답에서 숨기기 | [hide-withdrawn-author-id.md](hide-withdrawn-author-id.md) |
| [#864](https://github.com/likelion-backendschool-9th/pawmento/issues/864) | 신고 처리용 글 숨김과 글 상태 버전 제공 | [hide-reported-post.md](hide-reported-post.md) |
| [#364](https://github.com/likelion-backendschool-9th/pawmento/issues/364) | 글 좋아요와 북마크, 내 피드의 좋아요·북마크 탭 | [reaction.md](reaction.md) |

## 정한 것

- 카테고리는 코드가 아니라 테이블(`post_categories`)로 관리한다. 업체 후기처럼 카테고리를 더하거나 이름·순서를 바꾸거나 숨길 때 배포 없이 행만 바꾸고, 프론트엔드도 카테고리 목록 API로 탭을 만든다. 처음 카테고리는 프론트엔드 데모(#12)의 5개다: `LIFE`(반려 생활), `CARE`(건강·돌봄), `FUNERAL`(장례 정보), `MEMORIAL`(추모 방식), `MEMORY`(기억 나누기). (#21)
- 목록은 카테고리 하나를 골라서 본다. 전체 목록은 없다. 프론트엔드 설계([전체 데모](../app-demo/full-demo.md) #12-R7)와 맞추고, 추모 글이 다른 글 사이에 섞여 나오지 않게 하기 위해서다. (#21)
- 글·댓글의 모든 API는 로그인하고 접근 가능한 반려동물(소유 또는 가족 참여)이 1마리 이상인 회원만 쓴다. 관리자는 반려동물이 없어도 쓴다. 로그인하지 않으면 401, 반려동물이 없으면 403 `PET_REQUIRED`다. 커뮤니티는 반려동물을 등록한 회원의 공간이고, 프론트 진입 가드와 같은 규칙을 서버도 지킨다. ([access.md](access.md)) (고침 #790: #21은 목록과 상세를 로그인 없이 열었다)
- 글은 soft delete한다(`deleted_at`). 댓글이 붙은 뒤에도 댓글이 가리키는 글이 사라지지 않고, 신고 처리 때 지운 글을 확인할 수 있다. 지운 글은 목록·상세에서 404처럼 보인다. (#21)
- 고치기·지우기는 작성자만 한다. 작성자 확인은 도메인 객체(`Post`)가 하고, 아니면 403이다. (#21)
- 목록은 커서 기반이다(`cursor` = 마지막 글 id). 프론트엔드의 더 불러오기와 맞고, 글이 새로 올라와도 다음 페이지가 밀리지 않는다. (#21)
- 신고는 별도 도메인 `report`가 맡는다. community는 `report`가 부르는 입력 포트만 제공한다: 신고용 글 조회(지운 글은 빈 결과), 글 id 목록의 현재 상태 조회, 이후 처리 단계의 글 숨김. 신고 규칙과 운영 계약은 [report README](../report/README.md#정한-것)에 있다. (고침 #112: community가 신고 데이터와 관리자 API를 맡던 결정을 report 도메인 분리로 바꿈, #92 관리자 담당 동의)
- 숨긴 글은 공개 목록에서 빠지고, 상세는 비로그인·비작성자에게 404, 작성자에게만 200과 숨김 안내를 준다. 글은 관리자가 신고를 RESOLVED로 처리할 때만 숨긴다. ([관리자 계획 Q3·Q5](../admin/report-management.md#q3q5--처리기각과-게시글-숨김), #92)
- 좋아요는 커뮤니티 화면에서 "좋아요" 글자 없이 하트 아이콘과 수만 보인다. 추모 글을 포함한 모든 카테고리가 같다. 추모 글에 "좋아요"라는 말이 어울리지 않는 문제를 카테고리별 문구 없이 피하기 위해서다. ([reaction.md](reaction.md#정한-것)) (고침 #364: "함께 기억해요" 같은 문구 변경 검토를 대체)

## 데이터 구조 요약

`post_categories` 테이블

| 컬럼 | 설명 |
| --- | --- |
| `id` | 카테고리 id. 자동 증가 |
| `code` | API와 주소에 쓰는 코드(`CARE`). 고유 |
| `name` | 화면에 보이는 이름(`건강·돌봄`) |
| `sort_order` | 탭 순서 |
| `active` | 사용 여부. `false`면 목록에 나오지 않고 새 글을 쓸 수 없다 |

`posts` 테이블

| 컬럼 | 설명 |
| --- | --- |
| `id` | 글 id. 자동 증가 |
| `author_id` | 쓴 회원 id (`member.id`) |
| `category_id` | 카테고리 id (`post_categories.id`) |
| `title` | 100자 이내 |
| `body` | 5000자 이내 |
| `created_at` | 쓴 시각 |
| `updated_at` | 마지막으로 고친 시각 |
| `deleted_at` | 지운 시각. 지우지 않았으면 `null` |
| `hidden_at` | 숨긴 시각. 숨기지 않았으면 `null` |
| `version` | 동시 수정 확인용 버전(`@Version`). 고치거나 지우거나 숨길 때 오른다 |

## 아직 정하지 않은 것

- **업체 후기 카테고리**: README의 핵심 기능에는 있고 프론트엔드 데모에는 없다. 넣는 것은 `post_categories`에 행을 더하면 되고, 광고·비방 신고 사유를 함께 정한다.
- **카테고리 관리의 책임**: 카테고리 관리 화면을 community와 admin 중 어디가 데이터·API를 맡을지, 누가 만들지 관리자 설계(#45)에서 합의한다. 그전까지 카테고리는 DB에서 직접 바꾼다. (고침 #112: 신고·숨김의 책임은 정한 것으로 옮김)
- **작성자 닉네임**: 다른 도메인(`member`) 기능을 부르는 방식이 구조 문서에서 정해지면 목록·상세 응답에 더한다.
- **사진**: 파일 업로드(#33)가 생기고 multipart CSRF 처리가 정해진 뒤 더한다. 저장 방식은 정해졌다([배포 문서](../deploy.md#사진-저장-방식)).
- **편집 시작 버전 비교**: 글 수정(`PUT /posts/{id}`)은 요청이 들어올 때의 최신 글을 고치므로, 두 탭에서 차례로 저장하면 나중 저장이 앞 저장을 덮어쓴다. 409는 두 요청이 서버에서 겹칠 때만 난다(#21-S14). 응답에 `version`을 주고 수정 요청이 편집을 시작할 때의 `version`을 보내 다르면 409로 막을지 [#260](https://github.com/likelion-backendschool-9th/pawmento/issues/260)에서 정한다. (#104, #257 리뷰)
- **기억 나누기와 기록 연결**: 기록을 글에 붙일 때 원본을 참조할지 복사(스냅샷)할지. 복사하면 원본 기록의 공개 범위와 상관없이 글이 관리된다.
