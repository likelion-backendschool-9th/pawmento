# 다이어리 탈퇴 작성자

관련 이슈: [#155](https://github.com/likelion-backendschool-9th/pawmento/issues/155), [#511](https://github.com/likelion-backendschool-9th/pawmento/issues/511). 상위 계획은 [회원 탈퇴](../member/withdrawal.md)의 6. 하드 삭제(#155-R6)와 7. 작성자 표시(#155-R7)이고, 이 문서는 그중 다이어리 부분을 정한다. 다이어리 설계의 "이름 스냅샷과 탈퇴 후 표시 정책은 question과 맞춘다"([다이어리](family-diary.md))를 구체화한다.

## 한눈에
- 끝나면: 탈퇴 대기(30일 보관) 중인 회원이 다른 회원의 반려동물에 남긴 다이어리는 작성자가 "탈퇴한 회원입니다"로 보이고, 복구하면 원래 이름으로 돌아온다. 30일 뒤 하드 삭제되면 그 회원의 다이어리를 첨부 연결·다이어리 위치와 함께 모두 지운다. 다른 가족의 다이어리는 그대로다. (고침 #511)
- 결정 필요: 없음 (Q1·Q2 정함)
- 규모: 2단계

## 배경
- #207(#32)에서 다이어리가 쓸 때의 닉네임을 `diary_entries.author_name_snapshot`에 저장하게 됐다. 응답의 `author.displayName`은 이 스냅샷이다(`GetDiaryEntryResult`).
- 회원 탈퇴 계획(#155 Q1)은 다이어리가 작성자 id(`created_by`)만 가진다는 전제로 쓰였다. 스냅샷이 생겼으므로 질문 답변(`question_answer.author_name_snapshot`)과 같은 처리가 필요하다. 처리하지 않으면 보관 중에도 원래 이름이 보이고, 하드 삭제 뒤에도 이름이 다이어리에 남는다.
- 가족이 없어 30일 뒤 함께 지우는 반려동물의 다이어리는 [회원 탈퇴](../member/withdrawal.md) 6장 순서 3에서 지운다. 이 문서는 다른 회원의 반려동물에 남은 다이어리를 다룬다.
- 처음에는 하드 삭제 뒤에도 가족 반려동물의 다이어리를 남기고 이름 스냅샷만 바꾸기로 했다. 12/3 팀 결정([#511](https://github.com/likelion-backendschool-9th/pawmento/issues/511))으로 30일 뒤 모두 지우게 바뀌었다.

## 질문
- Q1 (정함, 고침 #511): 하드 삭제 때 스냅샷을 바꾸면서 `version`·`updated_at`을 어떻게 할지. 다이어리 담당은 "`version`만 올리고 `updated_at`은 그대로"에 동의했다(#504 리뷰). 그러나 #511로 다이어리를 지우게 되어 이름을 바꿀 일이 없으므로 이 질문은 필요 없어졌다.
- Q2 (정함): 다이어리의 표시 확인 출력 포트와 삭제 입력 포트는 member 담당이 만들고 다이어리 담당이 리뷰한다(#504 리뷰에서 다이어리 담당 동의, [회원 탈퇴](../member/withdrawal.md) 정한 것의 12/2 결정과 같음).

## 1. 보관 중 표시 (#155-R7)
diary는 작성자를 내리는 응답(목록 `GET /api/v1/diaries`, 상세, 생성·수정 응답)을 만들 때 한 페이지의 작성자 id(`created_by`)를 모아 member의 `FindWithdrawnMembersUseCase`(#477)에 한 번 묻는다. 결과에 있는 작성자는 `author.displayName`을 "탈퇴한 회원입니다"로 내린다. `author.memberId`는 그대로 준다(커뮤니티 `authorId`와 같음, [피드 #361-S18](../mypage/feed.md)). 저장된 스냅샷은 보관 중에 바꾸지 않으므로 복구하면 원래 이름이 그대로 보인다. 달력은 날짜별 개수만 주므로 바뀌지 않는다.

시나리오는 [회원 탈퇴](../member/withdrawal.md)의 #155-S24(보관 중), #155-S25(복구 후), #155-S26(하드 삭제 후)를 따른다. 이 문서에서 따로 정하지 않는다.

## 2. 하드 삭제 때 다이어리 지우기 (#155-R6)
하드 삭제 3단계([회원 탈퇴](../member/withdrawal.md) 6장 순서 2)에서 `created_by`가 그 회원인 다이어리를 반려동물과 상관없이 모두 지운다. 다이어리를 지울 때 첨부 연결을 지우고 media 입력 포트로 참조를 풀며, map의 다이어리 위치(지도 핀)도 함께 지운다. diary에 입력 포트 `DeleteMemberDiariesUseCase(memberId)`를 열고, member의 하드 삭제가 회원 삭제와 같은 트랜잭션에서 부른다. 다른 회원이 같은 반려동물에 남긴 다이어리는 그대로다. (고침 #511: 이름 지우기 → 삭제)

시나리오는 [회원 탈퇴](../member/withdrawal.md)의 #155-S14(가족 반려동물에 남긴 다이어리 삭제), #155-S30(다른 참조가 남은 사진), 실패 시 전체 롤백은 #155-S20을 따른다. 이 문서에서 따로 정하지 않는다.

## 범위 밖
- 가족 없는 반려동물의 다이어리 삭제: [회원 탈퇴](../member/withdrawal.md) #155-S20
- 질문 답변의 표시와 삭제: [회원 탈퇴](../member/withdrawal.md) Q1, #155-S14, #155-S24~S26
- "탈퇴한 회원입니다" 화면 표시(링크·아바타 등): 프론트엔드 이슈

## 작업 순서
1. 보관 중 표시 — #155-S24~S26의 다이어리 부분 ([회원 탈퇴](../member/withdrawal.md) 7단계)
   - 파일: diary의 작성자 탈퇴 확인 출력 포트와 `diary/adapter/out/member` 어댑터(member `FindWithdrawnMembersUseCase` 호출), 목록·상세·생성·수정 결과 조립
   - 확인: `./gradlew test --tests '*WithdrawalDisplayScenarioTest'`
2. 하드 삭제 때 다이어리 지우기 — #155-S14·S30의 다이어리 부분 ([회원 탈퇴](../member/withdrawal.md) 6장 3단계와 함께)
   - 파일: diary의 새 `DeleteMemberDiariesUseCase`·서비스, 다이어리 저장소의 작성자별 삭제, 첨부 연결 삭제와 media 참조 해제, map의 다이어리 위치 삭제 포트 호출
   - 확인: `./gradlew test --tests '*HardDeleteWithdrawnMembersTest'`

## 정한 것
- 탈퇴한 작성자 표시 문구는 커뮤니티([피드 #361-S18](../mypage/feed.md))·질문 답변과 같은 "탈퇴한 회원입니다"다.
- 보관 중에는 저장 데이터를 바꾸지 않고 표시할 때 확인한다. (회원 탈퇴 Q2와 같음)
- 하드 삭제 때 그 회원의 다이어리를 가족 반려동물에 남긴 것까지 모두 지운다. (회원 탈퇴 Q1, #511 12/3 결정)

## 가정
- 기존 보강 작업(`DiaryAuthorBackfill`)의 "알 수 없는 작성자"는 회원을 찾지 못한 예전 다이어리용이고, 이 문서의 표시와 별개다.

## 참고
- `diary/application/port/in/GetDiaryEntryResult.java`의 `Author(memberId, displayName)`와 `e.getAuthorName().value()`
- `diary/adapter/out/persistence/DiaryEntryJpaEntity.java`의 `authorNameSnapshot`
- `diary/adapter/out/member/DiaryMemberAuthorAdapter.java`: 쓸 때 닉네임을 읽는 기존 어댑터
- `member/application/port/in/FindWithdrawnMembersUseCase.java` (#477)
