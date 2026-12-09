# 관리자 문의에 저장 위치 삭제 작업의 지금 상태 보이기

[이슈 #1019](https://github.com/likelion-backendschool-9th/pawmento/issues/1019) · [문의하기 #956-R3·R6](inquiry.md) · [메일 철회 처리 절차](../member/location-withdrawal-by-mail.md#처리-절차)

## 한눈에

- 끝나면: 관리자가 위치 철회 문의 상세를 열면, 저장 위치 삭제 작업이 지금 끝났는지가 보인다. 처리할 때 "지우는 중"이던 작업이 끝난 뒤 상세를 다시 열면 "삭제 완료"가 보인다. 지금은 처리할 때 문의에 저장한 값이라 계속 "지우는 중"으로 보인다.
- 결정 필요: 없음. member 입력 포트를 더하는 것은 member 담당이 확인했다([정한 것](#정한-것)).
- 규모: 3단계, PR 2개(백엔드, 프론트).

## 요구사항

### #1019-R1 관리자 문의 응답의 작업 상태는 지금 상태

- 관리자 문의 목록·상세·답변 응답의 `locationRevocation.revocationStatus`는 member에 있는 그 작업의 지금 상태(`PROCESSING`·`COMPLETED`)다. 응답 필드 이름과 모양은 바꾸지 않는다. 이 세 응답은 같은 변환(`AdminInquiryResults`)을 써서 한곳만 고치면 같이 바뀐다.
- member에 입력 포트 `LoadLocationRevocationStatusesUseCase`를 더한다. `Map<Long, LocationRevocationStatus> statuses(Collection<Long> revocationIds)`이고, 기존 `LoadLocationRevocationPort`에 `id in (...)` 조회 하나를 더해 쓴다. 없는 ID는 결과 맵에 넣지 않는다.
- 목록은 한 페이지의 작업 ID를 모아 한 번에 읽는다. 작업 ID가 없는 문의(처리 전, `MEMBER_NOT_FOUND`, 저장 위치 삭제를 요청하지 않음)는 member를 부르지 않는다.
- member에 작업이 없으면(아래 [가정](#가정)) 문의에 저장한 처리 당시 값을 그대로 돌려준다.
- 철회 처리 응답(`POST …/location-revocation`)은 바꾸지 않는다. 처리한 바로 그때의 값이라 지금 상태와 같다.
- 문의에 저장한 처리 당시 값(`inquiry.revocation_status`)은 지우거나 고치지 않는다. 문의를 처리한 기록이다.

### #1019-R2 화면은 지금 상태로 보인다

- 관리자 문의 상세의 "삭제 작업 (처리 당시)"를 "삭제 작업"으로 바꾼다. 값은 지금처럼 `ID {작업 ID} · 지우는 중|삭제 완료`다.
- 작업이 끝나지 않았을 때(`PROCESSING`)의 안내는 "저장 위치를 지우는 중이에요. 상세를 다시 열면 지금 상태를 볼 수 있어요."로 바꾼다. 메일 철회 처리 절차 6번으로 확인하라는 문구는 뺀다. `COMPLETED`면 안내가 없다(지금과 같다).
- 철회 처리 직후에는 처리 응답의 값을 보인다(지금과 같다). 새로 고침 버튼이나 자동 다시 읽기는 두지 않는다.
- 데모는 처리한 위치 철회 문의를 "지우는 중"으로 보인다(지금과 같다). 업무 API는 부르지 않는다.

## 시나리오

### #1019-S1 끝난 작업을 다시 읽으면 삭제 완료 [테스트]

- Given 회원 A가 "저장된 위치도 지워 주세요"를 켜고 위치 철회 문의 1을 보냈고, 관리자가 철회를 처리해 작업 50이 `PROCESSING`으로 생겼다. 처리 응답의 `revocationStatus`는 `PROCESSING`이다.
- When 저장 위치 삭제 처리기가 작업 50을 `COMPLETED`로 바꾼 뒤, 관리자가 `GET /api/v1/admin/inquiries/1`과 `GET /api/v1/admin/inquiries?status=ANSWERED`를 부른다(답변을 저장한 뒤).
- Then 두 응답 모두 문의 1의 `locationRevocation`이 `revocationId: 50`, `revocationStatus: "COMPLETED"`다.
- Then 문의 테이블의 `revocation_status`는 `PROCESSING` 그대로다.

### #1019-S2 아직 지우는 중 [테스트]

- Given S1에서 처리기가 아직 돌지 않았다.
- When 관리자가 상세를 부른다.
- Then `revocationStatus`는 `PROCESSING`이다.

### #1019-S3 작업 ID가 없는 문의와 한 번에 읽기 [테스트]

- Given 목록 한 페이지에 처리 전 위치 철회 문의, `MEMBER_NOT_FOUND`로 종료된 문의, 저장 위치 삭제를 요청하지 않은 문의, 작업 50·51이 있는 문의 둘, 일반 문의가 있다.
- When 관리자가 전체 목록을 부른다.
- Then 작업 ID가 없는 문의는 `revocationId`·`revocationStatus`가 둘 다 null이고, 일반 문의는 `locationRevocation`이 null이다(지금과 같다).
- Then member 입력 포트는 작업 50·51을 담아 한 번만 불린다. 작업 ID가 없는 페이지에서는 불리지 않는다.

### #1019-S4 화면 문구 [테스트]

- Given 상세의 `revocationStatus`가 `PROCESSING`이다. 다른 경우로 `COMPLETED`다.
- Then 항목 이름은 "삭제 작업"이고 "처리 당시"라는 말이 없다. `PROCESSING`이면 "ID 50 · 지우는 중"과 다시 열면 지금 상태를 볼 수 있다는 안내가 보이고, `COMPLETED`면 "ID 50 · 삭제 완료"이고 안내가 없다.

### #1019-S5 실제 화면 [직접]

- Given 백엔드와 프론트를 함께 띄우고, 관리자가 위치 철회 문의를 처리해 작업이 `PROCESSING`이다.
- When DB에서 그 작업을 `COMPLETED`로 바꾼 뒤(처리기 스위치는 #775 전이라 꺼져 있다) 상세를 다시 연다.
- Then "삭제 작업 · ID n · 삭제 완료"가 보이고 안내 문구가 없다.

## 범위 밖

- 작업을 실제로 끝내는 처리기와 산책 연결: #775.
- [메일 철회 처리 절차](../member/location-withdrawal-by-mail.md#처리-절차) 6번(DB로 완료 확인)을 고치는 일. member 문서이고, 메일로 받은 철회는 문의가 없어 이 화면으로 볼 수 없다.
- 회원 화면에 삭제 진행 상태 보이기, 삭제가 끝났을 때 회원에게 알리기.
- 관리자 목록 화면에 작업 상태 열 더하기. 응답에는 실리지만 화면은 지금처럼 상세에서만 보인다.

## 작업 순서

1. member 입력 포트 — S1·S2·S3의 바탕
   - 파일: `member/application/port/in/LoadLocationRevocationStatusesUseCase.java`, `member/application/service/…`, `LoadLocationRevocationPort`에 ID 목록 조회, `LocationRevocationPersistenceAdapter`
   - member 담당 리뷰를 받는다.
2. 관리자 문의 응답에 지금 상태 싣기 — S1, S2, S3
   - 파일: `inquiry/application/port/out/`에 상태 조회 포트, `inquiry/adapter/out/member/`에 어댑터, `AdminInquiryResults`
   - 확인: Linux 컨테이너에서 `./gradlew test --tests '*Inquiry*'`
   - 1·2를 한 PR로 올린다.
3. 화면 문구 — S4, S5
   - 파일: `AdminInquiryManager.tsx`, `tests/`의 관리자 문의 테스트
   - 확인: 프론트 `npm run lint`, `npx tsc --noEmit`, 관련 node:test. S5는 백엔드와 함께 띄워 확인한다.
   - 2가 머지된 뒤 올린다. 그 전에 올리면 화면이 "처리 당시"라는 말을 빼고 옛 값을 보이기 때문이다.

## 정한 것

- member에 철회 작업의 지금 상태를 읽는 입력 포트를 이 이슈에서 만든다. member 담당이 구두로 확인했고(12/9), 구현 PR에서 member 패키지 변경을 member 담당에게 리뷰받는다.

## 가정

- member에 작업이 없는 경우는 회원 하드 삭제 때뿐이다. 이때 문의도 같이 지워지므로(#956-S7) 보통 생기지 않는다. 생기면 처리 당시 값을 돌려주고 오류를 내지 않는다.
- 상태는 `PROCESSING`·`COMPLETED`만 온다. `NONE`은 작업이 없을 때 회원 단위로 쓰는 값이라 작업 ID로 읽으면 나오지 않는다.
- 상세를 읽을 때마다 member를 한 번 부르는 비용은 작다(기본 키 조회). 캐시는 두지 않는다.

## 참고

- 처리 당시 값으로 둔 이유와 안내는 PR #1011 리뷰(P2)에서 정했다([#956 작업 순서 5](inquiry.md#작업-순서)).
- member의 `LoadLocationRevocationPort.findById`는 이미 있지만 출력 포트라 inquiry가 직접 쓰지 않는다. 도메인 사이는 입력 포트로만 부른다.
- 목록·상세·답변 응답은 모두 `AdminInquiryResults.of`를 거친다. 철회 처리 응답만 `InquiryRevocationResponse`로 따로 만든다.
