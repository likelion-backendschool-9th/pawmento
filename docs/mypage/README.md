# mypage

마이페이지(내 정보·내 활동 진입)에서 정한 것, member·pet과의 경계, 아직 정하지 않은 것을 모은다.

문서 폴더 이름은 제품 용어 `mypage`다. 화면 URL은 `/me`(마이 피드 자리), `/account`(계정), `/me/activity`다. API는 member·pet 등 기존 도메인을 조합한다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#45](https://github.com/likelion-backendschool-9th/pawmento/issues/45) | 설계 골격 | (이 README 초안) |
| [#51](https://github.com/likelion-backendschool-9th/pawmento/issues/51) | 마이페이지 본문 계획 문서 | 이 README, [home.md](home.md) |
| [#52](https://github.com/likelion-backendschool-9th/pawmento/issues/52) | 마이페이지 홈(내 정보·닉네임·반려동물 진입·로그아웃) | [home.md](home.md) |
| [#361](https://github.com/likelion-backendschool-9th/pawmento/issues/361) | 내 피드: 내 커뮤니티 글 모아 보기, 남의 피드 방문, 글에 사진 첨부 | [feed.md](feed.md) |

## 담당과 경계

회의(2026-11-16) 기준 도균 담당: **마이페이지**.

인증·세션 자체는 [member](../member/README.md) / [#14](https://github.com/likelion-backendschool-9th/pawmento/issues/14)다.

| 구분 | 위치 |
| --- | --- |
| 가입·로그인·로그아웃·쿠키·`GET /members/me`·닉네임 변경 API | member |
| 마이페이지 화면에서의 내 정보·닉네임 UI·반려동물 요약·진입·로그아웃 UI | mypage (#52) |
| 내 글 모아 보기(내 피드 `/me`, 남의 피드 `/feed/닉네임-태그`) | mypage 화면 + community 목록 API ([feed.md](feed.md), 고침 #361) |
| 북마크·좋아요한 글 모아 보기(`/me`의 해당 탭, 고침 #727) | mypage 피드 화면 + community 좋아요·북마크(#364) |
| 오른쪽 위 햄버거 메뉴(공지사항, 계정 설정, 로그아웃, 탈퇴, 개인정보 약관) | mypage (별도 이슈) |
| 반려동물 CRUD·모드 | [pet](../pet/README.md) / #46 |

mypage에서 인증을 다시 구현하지 않는다. 백엔드 `mypage` 패키지는 만들지 않는다. ([home.md](home.md))

## 정한 것

- 화면 URL `/me`, 문서·제품 용어 `mypage`. (#51, #52) 계정 화면은 `/account`다. (고침 #233: 계정 화면을 `/account`로 옮기고 `/me`는 마이 피드로 비움)
- MVP 홈(#52): 조회·**닉네임 변경(월 1회)**·반려동물 진입·로그아웃. ([home.md](home.md))
- **닉네임은 Asia/Seoul 달력월 기준 한 달에 한 번만 변경**할 수 있다. (Q1 답, #51/#52)
- 닉네임 변경 API는 **member**에 둔다. 경로·에러 `code`는 구현 전 합의. (#52)
- **(후속 UI)** 닉네임 저장 전 모달·팝업으로 「이 닉네임으로 확정할까요?」를 한 번 더 묻는 방안이 리뷰에서 제안됨. 자동 테스트 범위 밖, 프론트 닉네임 UI 구현 때 재검토. (#51 리뷰, [home.md](home.md))
- 내 활동·탈퇴·비밀번호 변경은 #52 범위 밖. (member·community 후속)

- 내 피드의 최종 탭은 내 글·앨범·좋아요·북마크, 다른 사람 피드는 게시글·앨범이다. `/me/activity`에 좋아요·북마크 목록을 중복 구현하지 않으며 후속 연결은 내 피드의 해당 탭으로 안내한다. 내 댓글은 기존 활동 경로의 후속 범위다. 프로필 편집 진입은 `/me`로 모으고 `/account`는 계정 관리를 유지한다. 이는 실제 서비스에 적용할 사용자 최종 디자인 결정이며, 자세한 동작은 [feed.md](feed.md)를 따른다. (고침 #727: #738 최신 화면 결정)

## 아직 정하지 않은 것

- 닉네임 변경 API의 정확한 경로·한도 초과 시 HTTP 상태/`code` (member와 합의)
- `/me/activity`와 community API 계약
- 탈퇴 API 일정(member)
