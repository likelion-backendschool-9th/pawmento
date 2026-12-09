# admin

운영자 화면·API의 담당 경계와 기능별 계획을 모은다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#45](https://github.com/likelion-backendschool-9th/pawmento/issues/45) | 설계 골격(이 README) | 이 문서 |
| [#92](https://github.com/likelion-backendschool-9th/pawmento/issues/92) | 신고 목록·상세·처리 계약 | [신고 관리 계획](report-management.md) |
| [#645](https://github.com/likelion-backendschool-9th/pawmento/issues/645) | 관리자 페이지 운영 조회와 가입·활성 현황 | [관리자 대시보드](dashboard.md) |
| [#666](https://github.com/likelion-backendschool-9th/pawmento/issues/666) | 신고 목록 화면 연동 | [신고 목록 화면 계획](report-list.md) |
| [#745](https://github.com/likelion-backendschool-9th/pawmento/issues/745) | 신고 상세 화면 연동 | [신고 상세 화면 계획](report-detail.md) |
| [#746](https://github.com/likelion-backendschool-9th/pawmento/issues/746) | 신고 처리·기각 화면 연동 | [신고 처리·기각 화면 계획](report-decide.md) |
| [#865](https://github.com/likelion-backendschool-9th/pawmento/issues/865) | 신고 상세에서 신고 당시 글 이미지 보기 | [신고 당시 이미지 계획](report-snapshot-images.md) |
| [#1088](https://github.com/likelion-backendschool-9th/pawmento/issues/1088) | 같은 글 대기 신고 보기와 묶어서 처리 | [같은 글 신고 계획](report-same-target.md) |
| [#751](https://github.com/likelion-backendschool-9th/pawmento/issues/751) | 가입·첫 기록 일별 집계 API | [가입·첫 기록 집계 계획](activation-metrics.md) |
| [#794](https://github.com/likelion-backendschool-9th/pawmento/issues/794) | 회원 조회 데모 | [회원 조회 계획](members.md) |
| [#800](https://github.com/likelion-backendschool-9th/pawmento/issues/800) | 질문 관리 데모 | [질문 관리 계획](questions.md) |
| [#750](https://github.com/likelion-backendschool-9th/pawmento/issues/750) | 질문 관리 화면 연동 | [질문 관리 화면 계획](question-screen.md) |
| [#824](https://github.com/likelion-backendschool-9th/pawmento/issues/824) | 관리자 화면에서 일반 홈으로 가기 | [홈 이동 계획](home-link.md) |
| [#752](https://github.com/likelion-backendschool-9th/pawmento/issues/752) | 운영 현황 화면 연동 | [운영 현황 화면 계획](dashboard-screen.md) |
| [#956](https://github.com/likelion-backendschool-9th/pawmento/issues/956) | 문의 관리(문의 답변·위치 동의 철회 처리) | [문의하기 저장과 관리자 답변](../inquiry/inquiry.md) |
| [#1017](https://github.com/likelion-backendschool-9th/pawmento/issues/1017) | 회원 기간 정지와 정지 중 쓰기 제한 | [회원 제재 계획](member-sanction.md) |
| [#1065](https://github.com/likelion-backendschool-9th/pawmento/issues/1065) | 공지사항 작성·수정·삭제와 회원 공지 조회 | [공지사항 계획](../notice/notice.md) |

## 구현 작업과 의존 관계

[PR #646](https://github.com/likelion-backendschool-9th/pawmento/pull/646)의 포함 범위다. 아래 경로는 관리자 웹 화면 기준이다. 새 기능 문서는 구현 이슈를 시작할 때 만들고 화면·API·수집·데모 표본을 같이 적는다. 실제 조회 화면은 해당 API가 배포되고 프론트가 연결된 때 연다.

| 페이지 | 기능 문서 | 이슈 | 구현 순서와 선행 계약 |
| --- | --- | --- | --- |
| 운영 현황 `/admin` | [대시보드](dashboard.md) · [가입·첫 기록 집계](activation-metrics.md) · [화면 연동](dashboard-screen.md) | [#744 공통 진입·데모](https://github.com/likelion-backendschool-9th/pawmento/issues/744) · [#747 신고 상태 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/747) · [#751 가입·첫 기록 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/751) · [#752 현황 연결](https://github.com/likelion-backendschool-9th/pawmento/issues/752) | 요약 카드는 각 집계 준비 후 연결한다. 최근 신고는 #666, 오류 요약은 #754를 사용한다. |
| 신고 관리 `/admin/reports` | [report-management.md](report-management.md#관리자-신고-화면-연동) · [목록 화면](report-list.md) · [상세 화면](report-detail.md) · [처리·기각 화면](report-decide.md) · [신고 당시 이미지](report-snapshot-images.md) · [같은 글 신고](report-same-target.md) · [합의 기준](#645-r1-신고-관리) | [#92 신고 계약](https://github.com/likelion-backendschool-9th/pawmento/issues/92) · [#666 목록](https://github.com/likelion-backendschool-9th/pawmento/issues/666) · [#745 상세](https://github.com/likelion-backendschool-9th/pawmento/issues/745) · [#746 처리·기각](https://github.com/likelion-backendschool-9th/pawmento/issues/746) | 상세와 처리는 #92의 해당 API가 연결되는 배포부터 연다. |
| 회원 조회 `/admin/members` | [members.md](members.md) · [기본 조회 API·화면](member-lookup.md) · [목록·소유 수·관련 신고](member-pets-reports.md) · [기간 정지](member-sanction.md) · [합의 기준](#645-r2-회원-조회) | [#665 기본 API·화면](https://github.com/likelion-backendschool-9th/pawmento/issues/665) · [#748 목록·소유 수·관련 신고](https://github.com/likelion-backendschool-9th/pawmento/issues/748) · [#1017 기간 정지](https://github.com/likelion-backendschool-9th/pawmento/issues/1017) | [#794 데모](https://github.com/likelion-backendschool-9th/pawmento/issues/794)에서 검색과 이력 동선을 확인한다. 실제 화면은 #665에서 기본 조회부터 연결하고(#749는 데모 완료로 닫힘) #748에 따라 전체 회원 목록, 소유 수와 신고·조치 이력을 연다. |
| 질문 관리 `/admin/questions` | [questions.md](questions.md) · [실제 화면](question-screen.md) · [#31 계약](../question/question-flow.md#권한과-도메인-경계-31-r1) | [#750 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/750) | [#800 데모](https://github.com/likelion-backendschool-9th/pawmento/issues/800)에서 목록·상세와 변경 동선을 확인한다. 실제 화면은 기존 #31 API를 연결한다. |
| 공지 관리 `/admin/notices` | [공지사항 계획](../notice/notice.md) | [#1065](https://github.com/likelion-backendschool-9th/pawmento/issues/1065) | notice 백엔드 API를 먼저 열고, 회원 공지사항 화면을 연결한 배포부터 관리자 화면의 실제 경로를 연다. 등록·사진 오류보다 먼저 한다. (고침 #1065) |
| 유입·활성 `/admin/traffic` · `/admin/feature-usage` · `/admin/retention` | `activity.md` · [합의 기준](#645-r6-트래픽기능-사용리텐션) | [#756 브라우저 행동](https://github.com/likelion-backendschool-9th/pawmento/issues/756) · [#757 수신·수집](https://github.com/likelion-backendschool-9th/pawmento/issues/757) · [#758 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/758) · [#759 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/759) | 수신 계약 후 브라우저 이벤트를 연결하고 수집·집계가 준비되면 방문·단계 이탈·리텐션·활성 시간을 연다. |
| 서비스 오류 `/admin/errors` | `errors.md` · [합의 기준](#645-r4-서비스-오류-현황) | [#753 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/753) · [#754 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/754) · [#755 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/755) | 등록과 사진 단계별 결과를 수집한 뒤 오류율·수집 상태·추적 ID를 연결한다. |
| AI·엽서 `/admin/ai-postcards` | `ai-postcards.md` · [합의 기준](#645-r7-ai-사용량과-엽서-기록-분석) | [#756 엽서 브라우저 행동](https://github.com/likelion-backendschool-9th/pawmento/issues/756) · [#760 작업·호출·이용 수집](https://github.com/likelion-backendschool-9th/pawmento/issues/760) · [#761 집계](https://github.com/likelion-backendschool-9th/pawmento/issues/761) · [#762 화면](https://github.com/likelion-backendschool-9th/pawmento/issues/762) | 수집과 집계가 준비되면 요청·호출·사용량·비용과 생성·열람·재생성을 연결한다. |

각 구현 이슈에는 PR 한 개를 연결한다. 기능 문서를 작성할 때 아래 요구사항과 [기능별 데모 표본 초안](https://github.com/likelion-backendschool-9th/pawmento/blob/1cb3c1a093481cc30aa5a2fa864dd881cb8c22b8/docs/admin/operations-demo-data.md)을 참고한다. 이벤트 수집과 운영 로그의 경계는 [수집·저장·조회 방식](#데이터-수집저장조회-방식)과 [담당과 합의할 사항](#담당과-합의할-사항)에 둔다. 확장 기능은 [후속 범위](#후속-범위)를 따른다.

## 기능별 요구사항과 시나리오

기능 문서가 생기기 전까지 [#646에서 합의한 요구사항](https://github.com/likelion-backendschool-9th/pawmento/pull/646)과 구현 기준을 여기에서 확인한다. 기능 이슈를 시작할 때 번호를 유지해 해당 문서로 옮기고 작업 표의 링크를 갱신한다. #645-R3·R5와 #645-S3·S6은 [대시보드](dashboard.md)에, #645-S1은 [신고 관리](report-management.md#645-s1-실제-신고-목록에서-신고-확인-직접)에 있다.

### #645-R1 신고 관리

#92의 [신고 관리 계약](report-management.md)과 [신고 목록 화면 연동 PR #480](https://github.com/likelion-backendschool-9th/pawmento/pull/480)을 이어 쓴다. 목록은 기존 `GET /api/v1/admin/reports`의 상태 필터와 커서를 그대로 사용한다. 접수 시각, 사유 유형, 대상 상태, 스냅샷 만료 여부는 기존 응답을 사용한다. 화면에서 현재 페이지 건수를 전체 미처리 건수로 표시하지 않는다. 신고 상세와 처리·기각, 스냅샷 열람과 조치 이력은 #92의 계약 및 작업 순서를 따른다.

### #645-R2 회원 조회

회원 조회는 운영 문의나 신고를 확인하는 메뉴다. 계정 정보는 읽기만 하고, 바꾸는 것은 기간 정지와 해제뿐이다. (고침 #1017: 회원 기간 정지를 더함, [회원 제재 계획](member-sanction.md)) 전체 회원 목록에서 고르거나 회원 ID 또는 정확한 닉네임·태그 조합으로 회원을 찾고, 계정 정보와 해당 회원의 관련 신고·조치 이력을 확인한다. (고침 #748: 전체 회원 목록을 더함, [#748-R4](member-pets-reports.md#748-r4-전체-회원-목록-api))

| 구분 | 원본과 응답 범위 |
| --- | --- |
| 회원 기본 정보 | member에서 회원 ID, 닉네임·태그, 계정 생성 시각, 계정 상태를 제공한다. (고침 #665: 가입 완료 시각과 구분해 계정 생성 시각을 쓴다) |
| 소유 반려동물 수 | pet에서 해당 회원이 현재 소유한 반려동물 수를 제공한다. 가족으로만 참여한 반려동물은 집계에서 제외한다. |
| 관련 신고·조치 | report에서 해당 회원이 신고자 또는 대상 작성자인 신고의 ID·관계·상태·시각을 제공한다. 접근 가능한 조치 이력은 기존 #92 권한과 스냅샷 보존 규칙을 적용한다. |

회원 화면은 이메일, 인증 정보, 개인 일기와 사진 원본을 조회하지 않는다. 화면에서는 기간 정지·해제 말고는 계정 상태 변경이나 권한 부여를 제공하지 않는다. (고침 #1017) 페이지가 필요한 신고 이력은 별도 페이지로 조회한다. 세부 API 경로·조회 포트·조회 가능한 계정 상태는 각 데이터 소유 담당과 합의한다.

#### #645-S2 회원과 관련 신고 조회 [테스트]

- Given 관리자가 있고 회원 A는 반려동물을 직접 소유하며, 다른 회원의 반려동물에도 가족으로 참여한다.
- When 관리자가 A를 조회한다.
- Then 공개 식별 정보와 계정 상태가 보이고, 소유 반려동물 수는 직접 소유한 건만 반영된다. A와 관계가 있는 신고와 허용된 처리 이력만 조회된다. 해당 결과가 없으면 빈 결과를 반환한다.

### #645-R4 서비스 오류 현황

초기 운영에서는 운영 로그로 장애를 확인한다. 수집을 시작할 때는 아래 기능의 결과부터 남기고, 수집이 확인된 뒤 관리자 화면에서 기간별로 조회한다.

| 기능 | 수집 단위 | 보여 줄 데이터 |
| --- | --- | --- |
| 반려동물 등록 | 서버 등록 요청의 최종 결과 | 기간별 시도·성공·실패 건수, 실패율, 주요 오류 분류와 최근 발생 시각 |
| 프로필 사진 처리 | 업로드·비동기 검증·프로필 연결의 단계별 최종 결과 | 단계별 시도·성공·실패 건수와 실패율, 주요 오류 분류와 최근 발생 시각 |

- 결과 기록에는 발생 시각, 기능, 단계, 성공·실패, 오류 분류, 요청 추적 ID와 중복 제거용 시도 ID가 필요하다. 반려동물 등록과 사진 연결의 결과는 지표를 각각 조회한다.
- 실패율은 같은 기간·기능·단계에서 `실패 건수 ÷ (성공 건수 + 실패 건수)`로 계산한다. 실패에는 형식·용량 등 사용자가 조치할 오류와 서버·저장소 오류를 구분해 기록한다. 처리 중과 사용자가 취소한 시도는 완료 건수에서 제외한다.
- 같은 비동기 결과가 다시 전달되면 같은 시도 ID로 한 번만 센다. 사용자가 새로 실행한 요청은 별도 시도로 기록한다. 수집 전 기간에는 수집 없음 상태를 표시한다. 수집 중단이 확인된 기간은 불완전으로 표시한다. 수집 범위 안에서 완료가 0건이면 실패율은 비어 있는 값으로 표시한다.
- 오류 조회에 원본 파일, 개인 기록 본문, 요청 본문이나 토큰을 저장하지 않는다. 추적 ID는 운영 로그에서 관련 요청을 찾는 데 사용한다.
- #627 적용 이후 사진 필수 신규 등록의 성공 시점은 검증된 사진과 프로필 연결이 커밋된 때다. 이 결과의 시각은 후속 등록률 집계의 근거로 사용할 수 있다.

#### #645-S4 초기 운영 로그 확인 [직접]

- Given 반려동물 등록과 프로필 사진 처리에서 각각 오류가 발생하고, 오류 수집 시작 전 기간이 있다.
- When 담당자가 각 요청의 추적 ID로 운영 로그를 확인하고, 관리자 화면에서 수집 시작 전 기간을 조회한다.
- Then 각 기능·단계의 실패를 운영 로그에서 찾을 수 있다. 관리자 화면에는 해당 기간의 수집 데이터가 없다고 표시한다.

#### #645-S5 단계별 실패율과 비동기 중복 방지 [테스트]

- Given 같은 사진 검증 실패 결과가 두 번 전달되고, 다른 시도 하나가 성공했으며, 추가 시도는 처리 중이다.
- When 관리자가 해당 기간의 사진 검증 결과를 조회한다.
- Then 성공 1건과 실패 1건으로 계산해 실패율 50%를 표시한다. 입력 오류와 서버 오류를 구분하고, 업로드·검증·연결 결과를 한 단계로 합산하지 않는다.

### #645-R6 트래픽·기능 사용·리텐션

기존 가입·첫 기록 집계 다음에 붙이는 운영 분석이다. 기능 비교 화면에서 도달한 회원 수, 완료율, 반복 사용, 이용 시간과 오류를 함께 보고 개선 순서를 판단한다.

| 화면에서 볼 지표 | 쌓을 데이터 | 수집·집계 방식 |
| --- | --- | --- |
| 트래픽 | 페이지 도착 시각, 화면 경로, 익명 방문 ID와 세션 ID. 서버 요청에는 경로 패턴, 상태 코드, 처리 시간 | 브라우저에서 방문 이벤트를 남기고, 서버 요청 경계에서 응답 완료 후 운영 메타데이터를 남긴다. 기간별 고유 방문자·세션과 시간대별 API 요청량·오류율·응답 시간 추이를 각각 조회한다. |
| 기능 사용과 이탈 | 이벤트 ID, 수집 버전, 사용자 또는 익명 ID, 세션, 기능·화면·단계, 시도 ID, 소요 시간, 성공·실패 사유 | 브라우저에서 실제 노출·클릭을, 서버에서 요청 시작·저장 완료·실패를 남긴다. 브라우저에서 시작한 흐름은 시도 ID로 서버 결과와 연결한다. 같은 이벤트 ID의 재전송은 한 번만 센다. |
| D1·D7 재방문율 | 가입 완료일, 이후 서비스 방문 이벤트와 회원 식별자 | 가입일이 같은 회원을 묶고 한국 시간으로 가입일 다음 날(D1), 7일 뒤(D7)에 재방문한 회원을 각각 센다. 해당 관찰일이 끝난 가입 집단만 표시하며 재방문 회원 수와 전체 인원을 함께 보여 준다. |
| 실제 이용 시간과 반복 사용 | 화면 활성·비활성 시각, 세션 ID, 기능 완료 시각, 사용자 식별자 | 브라우저는 전면에서 활동한 구간만 기록한다. 백그라운드와 유휴 구간을 제외하고 중복 구간은 한 번만 합한다. 세션별 이용 시간과 기능별 기간 내 반복 완료 회원 수를 따로 본다. |

가입, 사진까지 포함한 반려동물 등록 완료, 첫 일기 또는 질문 답변 저장을 먼저 연결한다. 이후 홈의 주요 진입점과 엽서 생성에 노출 → 클릭 → 시작 → 완료를 적용한다. 화면에서는 기능별 단계에 도달한 고유 인원과 다음 단계로 진행한 비율을 함께 표시한다. 이탈이 큰 단계는 소요 시간과 오류 사유를 보고 확인하며, 기록만으로 이유를 알기 어려우면 사용자 피드백을 함께 확인한다.

#### #645-S7 기능 단계·재방문·이용 시간 집계 [테스트]

- Given 한 회원이 핵심 기능을 여러 번 사용하고 같은 완료 이벤트가 재전송됐으며, 그 회원의 세션에 백그라운드 구간이 포함된다.
- When 관리자가 단계별·재방문·이용 시간 집계를 조회한다.
- Then 단계별 고유 회원 수와 중복 제거된 완료 횟수를 구분해 보여 준다. 이용 시간에는 활성 구간만 포함한다. D1·D7은 관찰일이 지난 가입 집단에서 각각 계산한다.

### #645-R7 AI 사용량과 엽서 기록 분석

사용자가 엽서를 요청한 작업과, 제공자에게 실제로 보낸 AI 호출을 구분한다. 엽서 작업 ID로 생성·열람·재생성 등의 결과와 AI 호출을 연결한다.

| 화면에서 볼 지표 | 쌓을 데이터 | 수집 위치 |
| --- | --- | --- |
| AI 사용량과 비용 | 엽서 작업 ID, 제공자 호출 ID 또는 내부 호출 시도 ID, 기능, 제공자·모델, 결과, 소요 시간, 입력·출력 토큰 또는 제공자의 과금 단위, 비용·통화·확정 여부 | 엽서 작업에서 생성 요청을 기록하고, AI 호출 어댑터에서 호출 결과와 제공자가 돌려준 사용량을 기록한다. 같은 작업의 재시도도 실제 호출별 사용량을 남긴다. |
| AI 엽서 생성 기록 | 엽서 작업 ID, 활용한 기록 유형과 개수, 기록 작성 시각, 생성 시작·완료·실패 시각, 실패 단계나 오류 코드 | 엽서 생성 작업의 주요 상태가 바뀔 때 남긴다. 활용한 기록은 일기·질문 답변 등 유형과 요약 메타데이터를 사용한다. |
| 엽서 이용 기록 | 엽서 작업 ID, 최초 열람 시각, 재생성 요청, 화면에서 지원하는 저장·다운로드 등의 행동 | 결과 화면에서 행동이 실제로 일어났을 때 이벤트를 남긴다. |

- 기간과 기능·모델별로 사용자 생성 요청 수, 실제 AI 호출 수, 성공률·재시도율, 생성 시간, 사용량·비용을 표시한다. 성공한 엽서 한 장당 비용에는 해당 기간 분석 대상 작업의 재시도 비용도 포함하고, 성공 건수가 0이거나 비용 정보가 부족하면 계산 가능 여부를 표시한다.
- 토큰을 제공하지 않는 이미지 생성은 제공된 과금 단위로 표시한다. 사용량을 받지 못한 호출은 미수집으로 표시한다. 추정 비용과 확정 비용은 구분하고, 통화가 다르면 각각 표시한다.
- 엽서 분석 화면에는 생성 완료율, 완료 후 열람률, 재생성률과 기록 유형별 분포를 표시한다. 완료율은 끝난 작업의 결과로 계산하고 진행 중인 건수를 함께 보여 준다. 열람률은 생성에 성공한 작업 중 열람된 비율이며, 재생성률은 분석 대상 작업 중 그 결과에서 재생성을 시작한 작업의 비율이다.
- 일기·답변 원문, 프롬프트, 생성 이미지 원본, 인증 값은 분석 데이터에 복제하지 않는다.

#### #645-S8 AI 재시도와 엽서 이용 지표 [테스트]

- Given 한 엽서 작업이 AI 호출에 한 번 실패하고 재시도에서 성공한 뒤 사용자가 결과를 여러 번 열었다.
- When 관리자가 해당 기간의 AI 사용량과 엽서 이용 집계를 조회한다.
- Then 생성 요청 1건, 실제 AI 호출 2건, 최초 열람 1건으로 집계한다. 제공된 사용량과 비용은 실제 호출별로 남긴다. 누락된 값의 상태는 미수집으로 구분한다.

## 데이터 수집·저장·조회 방식

1. **수집.** 브라우저는 방문·노출·클릭·활성 시간 등 화면 신호를 공용 이벤트 수신 경로에 전송한다. 백엔드는 가입 완료·기록 저장·등록 결과와 같은 성공 신호를 저장이 확인된 뒤 남긴다. 비동기 사진·엽서 작업은 작업 ID로 상태와 최종 결과를 남긴다. API 오류 로그는 요청·추적 ID, 환경, 배포 버전, 경로 패턴, 실행 단계와 코드만 수집해 같은 작업의 서버 로그를 찾을 수 있게 한다.
2. **저장·집계.** 기능 행동과 업무 결과, AI 호출 사용량, 운영 로그는 수집 목적과 조회 권한에 맞춰 보관한다. 시간·기능·단계·모델 등 필요한 값으로 집계하고, 이벤트 중복과 비동기 재시도를 구분한다. 수집이 시작된 날짜와 마지막 집계 시각을 기록한다. 기능 동작과 과거 데이터의 보존 기준은 담당 합의에서 확인한다.
3. **조회.** 관리자 화면은 기간을 먼저 고르고, 가입·활성은 기능별 단계와 가입일별 리텐션, 서비스 오류는 기능·단계·코드, AI 엽서 분석은 기능·모델과 엽서 이용 결과로 나눠 본다. 요약 건수·비율 바로 아래에 날짜별 추이와 분모를 표시한다. 로그 확인은 승인된 운영 로그에서 추적 ID로 이어서 조회한다.

## 조회 API 초안

신고 목록은 기존 경로를 사용한다. 아래 나머지 경로와 필드 이름은 담당 합의 뒤 확정한다. 기간 조회의 `from`과 `to`는 한국 시간 기준 시작일과 종료일이며 둘 다 포함한다.

| 요청 | 응답 |
| --- | --- |
| `GET /api/v1/admin/reports` | #92의 상태별 목록과 다음 커서 |
| `POST /api/v1/admin/members/lookup` | 회원 ID 또는 정확한 닉네임·태그 조회 결과와 계정 상태([#665](member-lookup.md)), 소유 반려동물 수([#748](member-pets-reports.md)) (고침 #665: 회원 식별자가 nginx 오류 로그에 남지 않게 JSON 본문으로 보냄) |
| `POST /api/v1/admin/members/list` | 전체 회원 목록(기본 조회와 같은 필드)과 다음 커서([#748](member-pets-reports.md)) (고침 #748: 전체 회원 목록을 더함, 커서가 회원 ID라 JSON 본문으로 보냄) |
| `POST /api/v1/admin/members/reports` | 관련 신고 요약(관계·상태·접수·처리 시각)과 다음 커서([#748](member-pets-reports.md)) (고침 #748: 회원 ID를 주소가 아니라 JSON 본문으로 보냄, 처리 메모는 신고 상세에서만 봄) |
| `GET /api/v1/admin/metrics/activation` | 일별 가입자 수와 첫 기록 저장 회원 수 |
| `GET /api/v1/admin/metrics/errors` | 날짜·기능·단계별 완료 결과, 오류 분류와 최근 발생 시각, 수집 범위 상태 |

확장 집계는 위 기본 집계를 확인한 뒤 별도 읽기 API로 연결한다. 요청 필터와 응답 단위는 트래픽·기능별 단계, 가입일별 리텐션·이용 시간, AI 호출·엽서 이용 데이터의 수집 계약에 맞춰 정한다.

## 담당과 합의할 사항

- **member·pet·report 담당**과 회원 조회에서 제공할 계정 상태, 검색 키, 소유 반려동물 건수와 관련 신고·조치 조회의 책임 및 포트를 확인한다. 기존 신고 목록은 #92 계약을 사용한다.
- **member·diary·question 담당**과 집계용 가입·저장 시각 및 작성자 식별자 제공 방식, 하드 삭제 원본의 집계 기준을 확인한다.
- **pet·media·배포 담당**과 사진 처리 단계마다 성공·실패 결과를 남기는 위치, 비동기 결과 중복 처리, 운영 로그의 추적 ID, 수집 보존 기간을 확인한다.
- **프론트·member·배포 담당**과 기능 이벤트 수신, 방문과 회원의 연결 시점, 활성 시간의 유휴 판정, 수집 보존 기간과 관리자 조회 권한을 확인한다.
- **postcard 담당**과 엽서 상태·기록 메타데이터와 AI 호출을 연결할 ID, 제공자별 토큰·과금 단위, 실제 비용 수집 경계를 확인한다.

## 후속 범위

1. **가입 후 24시간 내 반려동물 등록률.** 사진 연결까지 끝난 최초 등록 시각을 확보한 뒤 집계한다. 가입 후 24시간이 지난 신규 회원을 분모로 두고, 그중 가입 후 24시간 이내에 최초 등록을 완료한 회원을 센다. 등록 완료 시각은 오류·행동 데이터 수집 단계에서 미리 남길 수 있다.
2. **GA4·UTM 유입 분석.** 아래 #645-R8·R9에 따라 유입을 검증한 뒤 채널별 방문→가입 전환을 조회한다.
3. **서비스 오류 현황 확대.** 등록·사진 오류 현황을 운영한 뒤 전체 기능 오류율, 상세 검색과 알림을 추가한다.

질문 관리 화면은 #31의 담당과 기존 API 계약을 따른다. 공지사항은 [#1065](../notice/notice.md)를 따른다. (고침 #1065) 그 밖의 운영 콘텐츠 관리와 엽서 판매 관리는 기존 담당과 이슈를 따른다.

### #645-R8 URL의 UTM을 이용한 유입 추적

후속 범위에서는 공유 링크의 `utm_source`, `utm_medium`, `utm_campaign` 값을 사용한다. URL에 값을 붙이는 것은 무료다. 태그가 붙은 링크의 방문은 아래 GA4 도입 계획에서 수집한다. Pawmento의 회원 데이터와 함께 보는 가입 전환은 방문과 서버 가입 완료를 연결해 집계한다. [UTM 가이드](https://support.google.com/analytics/answer/10917952) · [Google Analytics 안내](https://marketingplatform.google.com/about/analytics/)

1. 브라우저 진입에서 UTM 세 값을 읽고 첫 방문의 익명 ID·세션과 함께 저장한다. 소셜 인증 이동 전에 보관해 돌아올 때 URL에서 UTM이 빠져도 사용할 수 있게 한다. URL에는 이메일, 회원 ID, 인증 값 등을 추가하지 않는다.
2. 테스트 공유 링크로 채널별 방문 집계가 구분되는지 먼저 확인한다. 이후 서버가 신규 가입 완료를 확인하면 그 가입을 보관된 방문 ID와 연결한다. 같은 방문과 연결된 재시도나 기존 계정 로그인은 가입으로 다시 세지 않는다.
3. 관리자 화면에 기간·채널·캠페인별 고유 방문자와 가입 완료 수를 표시한다. 이후 방문 집단이 관찰 기간을 채우면 동일 집단의 방문→가입 전환율을 표시한다. 연결할 수 없는 가입은 미확인 유입으로 표시하고 채널별 전환율에 임의 배분하지 않는다.

#### #645-S9 UTM 보존과 채널별 가입 집계 [테스트]

- Given 홍보 링크로 처음 방문한 사용자가 소셜 인증으로 이동했다 돌아오고, 별도의 기존 회원도 같은 링크로 방문한다.
- When 처음 방문한 사용자가 필수 동의를 저장해 가입을 완료하고 기존 회원은 로그인한다.
- Then 홍보 링크의 채널과 캠페인이 신규 가입에 연결된다. 기존 회원 로그인은 신규 가입에 포함하지 않는다. 연결된 방문이 없는 가입은 미확인 유입으로 집계한다.

### #645-R9 Google Analytics 4 도입

웹 유입과 제품 행동을 보는 도구로 **GA4 표준을 기본 도입안**으로 둔다. 아래 적용 순서는 UTM 후속 작업과 함께 진행한다. 현재 관리자 구현의 신고·회원 조회와 서버 기준 가입·첫 기록·운영 오류 집계는 각각의 기존 데이터로 제공한다.

| 단계 | 적용 방법 | 운영자가 보는 곳 |
| --- | --- | --- |
| 1. 태그와 페이지뷰 | 운영 GA4 속성과 검증용 속성을 나누고 각각 웹 스트림을 만든다. Next.js 공통 레이아웃에서 GA 태그를 한 번 불러오고 운영과 검증의 측정 ID를 분리한다. 최초 진입과 실제 화면 이동을 한 번씩 기록한다. | 검증용 DebugView에서 첫 진입과 화면 이동의 `page_view`를 확인한다. |
| 2. UTM과 가입 | 공유 링크의 UTM 세 값으로 유입을 수집한다. 서버에서 #645-R3의 가입 완료를 확인한 뒤 `sign_up` 이벤트를 한 번 보낸다. 이메일과 소셜 가입을 각각 검증한다. | GA4의 **트래픽 획득**에서 세션별 출처·매체·캠페인, **사용자 획득**에서 최초 유입을 본다. 채널별 가입 집계는 #645-S9의 방문 연결 기준에 맞춰 별도로 비교한다. |
| 3. 핵심 기능 이벤트 | 등록·첫 기록과 같은 서버 확인 결과를 `pet_registration_completed`, `first_record_saved` 등으로 추가한다. 필요하면 엽서 생성 시작·완료와 결과 열람을 추가하고, 기능·화면·단계처럼 허용한 분류값만 보낸다. | GA4 탐색에서 가입 → 반려동물 등록 → 첫 기록의 단계별 진행을 확인한다. Pawmento의 가입일 기준 D1·D7과 이용 시간 정의는 GA4 리포트와 대조한 뒤 표시한다. |
| 4. 관리자 조회 연동 검토 | GA4 기본 리포트에서 수집과 지표를 먼저 검증한다. Pawmento 관리자 화면에도 유입 요약이 필요하면 서버에서 GA4 Data API의 날짜·채널 단위 집계를 읽고 캐시하는 안을 검토한다. | 관리자 화면에 데이터 출처와 갱신 시각을 표시한다. 조회 실패나 할당량 초과는 마지막 정상 값과 갱신 지연 상태로 구분한다. |

- **페이지뷰 중복 방지.** 인증 콜백에는 페이지뷰를 보내지 않고, 동적 화면은 경로 패턴과 허용된 UTM 값으로 전송하도록 수동 `page_view`를 우선 검토한다. 수동을 선택하면 태그의 자동 페이지뷰와 향상된 측정의 브라우저 기록 기반 페이지뷰를 함께 끄고, 새로고침·앱 내 이동·뒤로가기를 검증한다. [Google 페이지뷰 가이드](https://developers.google.com/analytics/devguides/collection/ga4/views)
- **운영 활성화 조건.** 개인정보 처리방침 제9조는 광고·이용 분석용 쿠키를 쓰지 않는다고 안내한다. 프론트·member·배포 담당이 분석 쿠키 사용 여부, 태그의 수집 범위, 필요한 동의와 거부·철회 시 동작을 운영 적용 전에 확정한다. 검증 환경에서 실제 쿠키·브라우저 저장소와 네트워크 요청을 확인해 공개 처리방침과 대조한다. 설정이 현재 고지와 다르면 필요한 고지와 동의 절차를 운영에 먼저 반영하고, 실제 동작이 공개된 내용과 일치하는지 확인한 뒤 운영 태그를 켠다. 확인 전까지 운영 수집은 꺼 둔다. [개인정보 처리방침 제9조](https://github.com/likelion-backendschool-9th/pawmento/blob/7c86ae739e9b1da957a7bb1ebfe8a97f73d8e7c3/frontend/features/legal/privacyPolicy.ts#L132-L145) · [Google 태그의 기본 쿠키](https://developers.google.com/analytics/devguides/collection/ga4/tag-options?hl=en#gtagjs)
- **전송 필드와 책임.** 페이지 주소·리퍼러·이벤트 매개변수는 허용 목록으로 관리한다. URL의 인증 코드·토큰, 이메일·닉네임, 회원·반려동물 내부 ID, 일기·답변 원문과 AI 프롬프트는 GA4 전송에서 제외한다. 이 설정은 자동 수집 이벤트에도 적용되는지 검증한다. 운영 속성 소유자·조회 권한·수집 활성 조건은 프론트·member·배포 담당이 확인한다. [Google Analytics 개인 식별 정보 안내](https://support.google.com/analytics/answer/6366371)
- **수치의 출처.** GA4는 웹 유입과 도달·행동 분석에 사용한다. 서비스의 실제 가입·등록·기록 저장 건수, 오류 로그, AI 호출·토큰·비용은 서버 기록에서 집계한다. 관리자 화면 연동을 진행하면 Data API 조회 권한과 할당량을 확인하고 브라우저에는 API 자격 증명을 제공하지 않는다. [GA4 Data API 할당량](https://developers.google.com/analytics/devguides/reporting/data/v1/quotas)

참고 [GA4 SPA 측정](https://developers.google.com/analytics/devguides/collection/ga4/single-page-applications) · [GA4 추천 이벤트](https://developers.google.com/analytics/devguides/collection/ga4/reference/recommended-events) · [획득 리포트 기준](https://support.google.com/analytics/answer/14731736)

#### #645-S10 GA4 태그·이벤트 검증 [직접]

- Given 검증용 측정 ID가 설정된 환경과 테스트 UTM 링크, 새 브라우저 세션이 있다.
- When UTM 링크에서 진입해 새로고침, 앱 내 화면 이동, 뒤로가기, 이메일·소셜 신규 가입과 기존 계정 로그인을 진행한다.
- Then DebugView에서 최초 진입과 이동마다 `page_view`가 한 번씩 보이고, 신규 가입 완료에서만 `sign_up`이 한 번 보인다. 운영 측정 ID에 검증 이벤트가 섞이는지, 전송하는 경로와 이벤트 매개변수에 인증 값이나 개인정보가 포함되는지도 확인한다. 이후 획득 리포트에서 캠페인 값과 가입 흐름을 대조한다.
- 새 브라우저 세션에서 첫 방문과 화면 이동 시 생성되는 분석 쿠키·저장 항목, GA 요청과 전송 필드를 확인한다. 동의가 필요한 설정이라면 선택 전·허용·거부·철회 상태를 각각 확인한다. 결과가 활성화 시점에 공개될 처리방침 및 동의 안내와 일치해야 운영 태그를 켠다. (고침 #645: 공개 고지와 실제 수집이 일치하는지 확인)

## 담당과 경계

회의(2026-11-16) 기준 도균 담당 후보:

- 커뮤니티 **신고 관리**
- 우체통 **엽서 판매 관리**

겹치지 않게 둘 것:

- **관리자 계정·역할(권한)** 자체는 계정(member) 담당(다윗)
- 관리자 API 경로는 `/api/v1/admin/**`로 통일하고 관리 대상 도메인이 유스케이스와 컨트롤러를 소유한다. 질문은 `/api/v1/admin/questions`를 사용한다. (고침 #31: PR #163에서 결정한 경로 규칙을 담당·경계로 이동)
- **질문 풀 관리** API·화면은 [질문 도메인의 API 계약](../question/family-question.md#api-제안)(#30 / #31, 선아)을 따른다. 질문 관리자 경로는 `/admin/questions`이며 question 도메인의 AdminQuestionController에 둔다. 공통 `/api/v1/admin`·`/api/v1/admin/**` 보안 경로 검사와 유스케이스의 현재 ADMIN 재확인을 함께 적용한다([권한 계약](../question/family-question.md#가족-권한과-의존성)). (고침 #31: PR #163 관리자 공통 경로와 별도 컨트롤러 적용) 이 폴더에서 질문 CRUD를 다시 정의하지 않는다.

인증: 로그인·`ADMIN` 역할 검사는 member/security와 맞춘다. 관리자 전용 경로 테스트는 #14-S8이 예고한 대로 경로가 생길 때 요청 전체로 확인한다.

## 관리자 페이지 단계

- 신고 관리·회원 조회 → 가입·첫 기록 집계 → 공지사항 → 반려동물 등록·프로필 사진 오류 수집 및 조회 순서로 진행한다. (#645) (고침 #1065: 운영자가 회원에게 알릴 수단이 없어 오류 집계 앞에 공지사항을 넣음)
- 엽서 판매 운영 조회는 우체통·판매 일정에 맞춘 별도 범위다.

## 아직 정하지 않은 것

- 엽서 판매의 데이터 소유 도메인(postcard / admin 패키지 여부). 신고는 `report` 도메인이 맡는다([report README](../report/README.md#정한-것)). (고침 #112)
- 관리자 계정·역할 부여 API의 방식은 member 담당과 별도로 정한다.
