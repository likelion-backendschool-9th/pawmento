# question

모드별 질문과 가족 질문·답변에서 여러 이슈에 걸쳐 정한 것, 다른 도메인과의 경계, 아직 정하지 않은 것을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#30](https://github.com/likelion-backendschool-9th/pawmento/issues/30) | 다이어리·질문·미디어 설계 문서 작업 | [가족 질문 설계](family-question.md) |
| [#31](https://github.com/likelion-backendschool-9th/pawmento/issues/31) | 모드별 질문 관리와 가족 질문 답변 | [가족 질문 설계](family-question.md), [구현 계획](question-flow.md) |
| [#32](https://github.com/likelion-backendschool-9th/pawmento/issues/32), [#31](https://github.com/likelion-backendschool-9th/pawmento/issues/31), [#133](https://github.com/likelion-backendschool-9th/pawmento/issues/133) | 다이어리·질문의 가족 연동 | [가족 연동](../diary/family-integration.md) |
| [#514](https://github.com/likelion-backendschool-9th/pawmento/issues/514) | 질문 화면 실제 API 연결 | [frontend-connection.md](frontend-connection.md) |
| [#155](https://github.com/likelion-backendschool-9th/pawmento/issues/155), [#511](https://github.com/likelion-backendschool-9th/pawmento/issues/511) | 탈퇴한 작성자 표시와 30일 뒤 답변 지우기 | [회원 탈퇴](../member/withdrawal.md) |
| [#802](https://github.com/likelion-backendschool-9th/pawmento/issues/802) | 관리자 첫 기록 집계용 작성자·최초 저장 시각 조회 | [activation-metrics.md](../admin/activation-metrics.md#담당-도메인과-확인할-계약) |

관리자 질문 관리 화면은 [admin](../admin/README.md)에서 다룬다. 질문 CRUD 계약은 이 도메인의 [API](family-question.md#api-제안)를 따른다.

## 정한 것

### 도메인 경계

- 질문·답변은 다이어리와 따로 저장한다. 답변 저장이 다이어리 행이나 달력 건수를 만들지 않고, 답변 ID는 `diaryId`와 별개다. (#31)
- 답변 저장 트랜잭션은 question 안에서 끝난다. 다른 도메인과는 media 참조 포트만 함께 쓴다. (#31)
- 질문 답변은 지도 연동 대상이 아니다. (#32)
- 관리자 첫 기록 집계(#751)에는 입력 포트 두 개로 답변 정보를 준다. `ListQuestionAnswerAuthorsUseCase`는 저장 시각(`answered_at`)이 `[from, toExclusive)`인 답변의 작성자 id를, `FindFirstQuestionAnswerTimesUseCase`는 받은 작성자마다 남아 있는 답변 중 가장 이른 저장 시각을 준다(기간 이전 답변도 보고, 답변이 없는 작성자는 뺀다). 일상·정원 모드 답변을 같은 기록으로 세고, 답변을 고쳐도 `answered_at`은 바뀌지 않는다. 답변 삭제는 하드 삭제라 지우면 남은 답변으로 다시 계산하고, 탈퇴 보관 중인 회원의 답변도 하드 삭제 전까지 포함한다. 관리자 질문 API와 달리 이 두 포트는 질문 쪽에서 역할을 확인하지 않고, 관리자 쪽이 부르기 전에 현재 ADMIN 역할을 확인한다([#645-R5](../admin/dashboard.md#645-r5-관리자-권한과-응답)). (#802, 12/6 D-Gyun103님과 합의)

### 질문과 진행

- ACTIVE는 함께 지내는 일상을, GARDEN은 함께했던 기억을 묻는다. 질문은 모드별 풀에서 서버가 고른다. (#31)
- 진행 위치는 반려동물·모드마다 하나다. 가족 모두 같은 현재 질문을 본다. 한 명이 처음 답해도 그날은 같은 회차를 본다. 최초 답변일의 다음 날 00:00(한국 시간)부터 다음 보장 요청이 가족 공통 다음 질문을 배정한다. (#31, 고침 #31: 최초 답변 이후 자정까지 회차 유지)
- 답할 때까지 질문을 바꾸지 않는다. 자정이나 다시 들어오는 것만으로 바뀌지 않는다. (#31)
- 배정할 때 질문 본문과 모드를 스냅샷으로 남긴다. 관리자가 원본을 고치거나 끄더라도 이미 배정한 질문과 답변 문구는 그대로다. 질문을 물리적으로 지우는 API는 없다. (#31)
- 활성 질문이 없으면 다음 질문 배정만 409이고, 기존 질문 조회와 답변 저장은 된다. (#31)
- 모드를 바꾸면 그 모드의 진행을 이어서 보고, 이전 모드의 질문과 이력은 남는다. (#31)
- 다음 질문을 고를 때 직전 원본 질문은 뺀다. 그 모드에 켜진 질문이 그것뿐이면 같은 질문을 다시 낸다(`QuestionProgress.candidates`). (#31)

### 답변

- 같은 질문에 가족이 각자 답할 수 있다. 질문 회차당 한 사람이 답변 하나다. (#31)
- 답변 날짜는 질문을 받은 날이 아니라 서버에 처음 저장한 날(Asia/Seoul)이다. 고쳐도 바뀌지 않는다. (#31)
- 지난 질문에 가족이 답을 더해도 현재 진행은 바뀌지 않는다. 답변을 고치거나 지워도 진행을 되돌리지 않는다. (#31)
- 본문은 공백을 뺀 1~3,000자로 필수이고, 사진·음성 녹음을 함께 붙일 수 있다. 파일 규칙은 [media](../media/README.md)를 따른다. (#31, #33)
- 첨부 연결이 실패하면 답변·참조 수·가족 진행을 모두 되돌린다. (#31)
- 수정·삭제는 `version`으로 충돌을 막는다. 삭제는 `version` 쿼리가 필수다. (#31)

### 권한과 작성자

- OWNER·FAMILY 모두 읽고 답할 수 있다. 수정은 작성자 본인만 한다. 삭제는 작성자 본인과 소유주가 할 수 있다. (PR #297, #133) 존재하는 반려동물의 비가족은 403, 없는 반려동물은 404다. ([가족 연동](../diary/family-integration.md#권한-계약), #133)
- 작성자 이름은 쓸 때의 닉네임을 스냅샷으로 남긴다. 가족에서 나가거나 내보내져도 답변은 남은 가족에게 보이고, 나간 사람은 더 볼 수 없다. (#31)
- 계정을 탈퇴하면 30일 보관 동안 작성자를 "탈퇴한 회원입니다"로 보이고, 하드 삭제 때 그 회원의 답변과 첨부를 지운다. 회차 완료와 가족 진행은 그대로다. ([회원 탈퇴](../member/withdrawal.md), #511)
- 가족이 없는 반려동물에 답변이 남아 있으면 반려동물을 지울 수 없다. 배정만 있고 답변이 없으면 막지 않는다. ([pet](../pet/README.md#정한-것), #31)
- 질문 풀은 ADMIN만 `/admin/questions`에서 관리한다. 보안 설정의 `/api/v1/admin/**` 검사에 더해 유스케이스에서도 현재 역할을 다시 확인한다. 관리자라도 가족 답변을 볼 수는 없다. (#31)

## 데이터 구조 요약

상세는 [가족 질문 설계](family-question.md#데이터-구조-제안)에 있다.

| 테이블 | 설명 |
| --- | --- |
| `question` | 원본 질문. `mode`(ACTIVE/GARDEN), `content`(300자), `enabled`, 초기 데이터용 `seed_key` |
| `question_prompt` | 반려동물·모드에 배정한 질문 회차. 질문 스냅샷, `sequence`, 배정·완료 시각 |
| `question_progress` | 반려동물·모드마다 하나인 현재 질문 위치(PK `pet_id`, `mode`) |
| `question_answer` | 가족 한 명의 답변. 작성자와 이름 스냅샷, 본문, 최초 저장 시각·날짜. 회차+작성자가 겹치지 않는다. 관리자 첫 기록 집계용 인덱스 `(answered_at, author_member_id)`·`(author_member_id, answered_at)`(#802) |
| `question_answer_attachment` | 답변 첨부(`answer_id`, `asset_id`, `sort_order`). 다이어리 첨부와 별개 |

## 아직 정하지 않은 것

- 직전 질문보다 더 긴 기간 동안 같은 질문을 다시 내지 않을지와, 질문을 다 쓴 뒤의 재배정
- 소유주 이전 뒤 질문 접근·삭제 권한과 기록 보존의 통합 검증 범위 ([#31](https://github.com/likelion-backendschool-9th/pawmento/issues/31)에 남은 항목)
- 범위 밖으로 둔 것: AI 질문 생성, 푸시, 질문 통계
