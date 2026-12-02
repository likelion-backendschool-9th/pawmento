# 다이어리 탈퇴 작성자

관련 이슈: [#155](https://github.com/likelion-backendschool-9th/pawmento/issues/155). 상위 계획은 [회원 탈퇴](../member/withdrawal.md)의 6. 하드 삭제(#155-R6)와 7. 작성자 표시(#155-R7)이고, 이 문서는 그중 다이어리 부분을 정한다. 다이어리 설계의 "이름 스냅샷과 탈퇴 후 표시 정책은 question과 맞춘다"([다이어리](README.md))를 구체화한다.

## 한눈에
- 끝나면: 탈퇴 대기(30일 보관) 중인 회원이 다른 회원의 반려동물에 남긴 다이어리는 작성자가 "탈퇴한 회원입니다"로 보이고, 복구하면 원래 이름으로 돌아온다. 30일 뒤 하드 삭제되면 그 다이어리에 저장된 이름 스냅샷도 "탈퇴한 회원입니다"로 바뀌어 DB에 이름이 남지 않는다. 다이어리 본문·제목·날짜·첨부·위치는 그대로다.
- 결정 필요: Q1, Q2 (다이어리 담당)
- 규모: 2단계

## 배경
- #207(#32)에서 다이어리가 쓸 때의 닉네임을 `diary_entries.author_name_snapshot`에 저장하게 됐다. 응답의 `author.displayName`은 이 스냅샷이다(`GetDiaryEntryResult`).
- 회원 탈퇴 계획(#155 Q1)은 다이어리가 작성자 id(`created_by`)만 가진다는 전제로 쓰였다. 스냅샷이 생겼으므로 질문 답변(`question_answer.author_name_snapshot`)과 같은 처리가 필요하다. 처리하지 않으면 보관 중에도 원래 이름이 보이고, 하드 삭제 뒤에도 이름이 다이어리에 남는다.
- 가족이 없어 30일 뒤 함께 지우는 반려동물의 다이어리는 [회원 탈퇴](../member/withdrawal.md) 6장 순서 2에서 행째 지우므로 이 문서의 대상이 아니다. 이 문서는 다른 회원의 반려동물에 남은 다이어리만 다룬다.

## 질문
- Q1 (다이어리 담당): 하드 삭제 때 스냅샷을 바꾸면서 `version`·`updated_at`을 어떻게 할지. 제안: 질문 답변과 같게 `version`만 올리고 `updated_at`은 그대로 둔다. 사용자가 고친 것이 아니어서 수정 시각이 바뀌어 보이면 안 되고, `version`은 행이 바뀐 것을 낙관적 잠금에 알리기 위해 올린다.
- Q2 (다이어리 담당): 다이어리의 표시 확인 출력 포트와 이름 지우기 입력 포트를 member 담당이 만들고 다이어리 담당이 리뷰하는 방식이 괜찮은지. ([회원 탈퇴](../member/withdrawal.md) 정한 것의 12/2 결정과 같은 방식)

## 1. 보관 중 표시 (#155-R7)
diary는 작성자를 내리는 응답(목록 `GET /api/v1/diaries`, 상세, 생성·수정 응답)을 만들 때 한 페이지의 작성자 id(`created_by`)를 모아 member의 `FindWithdrawnMembersUseCase`(#477)에 한 번 묻는다. 결과에 있는 작성자는 `author.displayName`을 "탈퇴한 회원입니다"로 내린다. `author.memberId`는 그대로 준다(커뮤니티 `authorId`와 같음, [피드 #361-S18](../mypage/feed.md)). 저장된 스냅샷은 보관 중에 바꾸지 않으므로 복구하면 원래 이름이 그대로 보인다. 달력은 날짜별 개수만 주므로 바뀌지 않는다.

시나리오는 [회원 탈퇴](../member/withdrawal.md)의 #155-S24(보관 중), #155-S25(복구 후), #155-S26(하드 삭제 후)를 따른다. 이 문서에서 따로 정하지 않는다.

## 2. 하드 삭제 때 이름 지우기 (#155-R6)
하드 삭제 3단계([회원 탈퇴](../member/withdrawal.md) 6장 순서 3)에서 질문 답변과 함께, 다른 반려동물에 남은 그 회원 다이어리의 `author_name_snapshot`을 "탈퇴한 회원입니다"로 바꾼다. 본문·제목·사건 날짜·작성 시각·첨부·위치·`created_by`는 그대로 둔다. diary에 입력 포트 `AnonymizeDiaryAuthorUseCase(memberId)`를 열고, member의 하드 삭제가 회원 삭제와 같은 트랜잭션에서 부른다. 한 회원의 다이어리를 한 번의 갱신으로 바꾼다.

#155-S29 하드 삭제 뒤 다이어리 이름 [테스트]
- Given A가 회원 E의 반려동물 하루에 다이어리 1개(제목, 사진 1장, 위치 있음)를 남기고 탈퇴한 지 31일 지났다
- When  하드 삭제 작업을 실행한다
- Then  그 다이어리의 `author_name_snapshot`이 "탈퇴한 회원입니다"이고, `created_by`·제목·본문·날짜·첨부·위치는 그대로다
- Then  E가 하루의 다이어리를 조회하면 작성자 표시 이름이 "탈퇴한 회원입니다"다(#155-S26)
- Given 정리 중 하나가 실패한다
- Then  A의 삭제 전체가 롤백되고 스냅샷도 원래 이름 그대로다(#155-S20과 같은 규칙)

## 범위 밖
- 가족 없는 반려동물의 다이어리 삭제: [회원 탈퇴](../member/withdrawal.md) #155-S20
- 질문 답변의 표시와 이름 지우기: [회원 탈퇴](../member/withdrawal.md) Q1, #155-S14, #155-S24~S26
- "탈퇴한 회원입니다" 화면 표시(링크·아바타 등): 프론트엔드 이슈

## 작업 순서
1. 보관 중 표시 — #155-S24~S26의 다이어리 부분 ([회원 탈퇴](../member/withdrawal.md) 7단계)
   - 파일: diary의 작성자 탈퇴 확인 출력 포트와 `diary/adapter/out/member` 어댑터(member `FindWithdrawnMembersUseCase` 호출), 목록·상세·생성·수정 결과 조립
   - 확인: `./gradlew test --tests '*WithdrawalDisplayScenarioTest'`
2. 하드 삭제 이름 지우기 — #155-S29 ([회원 탈퇴](../member/withdrawal.md) 6장 3단계와 함께)
   - 파일: diary의 새 `AnonymizeDiaryAuthorUseCase`·서비스, 다이어리 저장소의 작성자별 일괄 갱신
   - 확인: `./gradlew test --tests '*HardDeleteWithdrawnMembersTest'`

## 정한 것
- 탈퇴한 작성자 표시 문구는 커뮤니티([피드 #361-S18](../mypage/feed.md))·질문 답변과 같은 "탈퇴한 회원입니다"다.
- 보관 중에는 저장 데이터를 바꾸지 않고 표시할 때 확인한다. 하드 삭제 때 한 번만 스냅샷을 바꾼다. (회원 탈퇴 Q2와 같음)
- 작성자 id(`created_by`)는 하드 삭제 뒤에도 그대로 둔다. (회원 탈퇴 Q1과 같음)

## 가정
- `DiaryAuthorName`은 공백이 아니고 255자 이하면 받으므로 "탈퇴한 회원입니다"를 그대로 저장할 수 있다.
- 기존 보강 작업(`DiaryAuthorBackfill`)의 "알 수 없는 작성자"는 회원을 찾지 못한 예전 다이어리용이고, 이 문서의 표시와 별개다.

## 참고
- `diary/application/port/in/GetDiaryEntryResult.java`의 `Author(memberId, displayName)`와 `e.getAuthorName().value()`
- `diary/adapter/out/persistence/DiaryEntryJpaEntity.java`의 `authorNameSnapshot`
- `diary/adapter/out/member/DiaryMemberAuthorAdapter.java`: 쓸 때 닉네임을 읽는 기존 어댑터
- `member/application/port/in/FindWithdrawnMembersUseCase.java` (#477)
