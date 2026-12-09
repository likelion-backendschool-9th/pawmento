# 검증 범위 대응표

## 위치 저장 경로와 지도 리뷰 반영 (#53)

#34 후속 설계에서 같은 앱·같은 DB의 위치 쓰기를 다이어리로 통일한다. 아래는 **계획된 확인 위치**의 변경이다. 이 PR에서 구현 테스트를 삭제·이동하거나 기능 통과를 주장하지 않는다. 기존 시나리오 번호는 유지한다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #19-S1·S2·S4: 별도 위치 PUT/DELETE로 저장·좌표 검증·삭제 | diary body 테스트 #32-S16·S17 및 map 입력 포트 테스트 #44-S1·S4·S5·S6 | 단일 body의 권한·검증·원자성·지도 반영. 별도 위치 PUT/DELETE는 만들지 않아 해당 HTTP 경로의 정상 저장 테스트는 없음 |
| #19-S7의 쓰기 거부·작성자 확인 역조회 | diary 권한 #32-S2·S12, #44-S8 | map 외부 쓰기/역조회 포트가 없어 해당 호출 테스트는 없음. map 핀 조회의 미인증·타 작성자 미노출은 #19-S7에서 유지 |
| #44-S7·#32-S18: 지도 실패 시 일기 보존·비동기 재시도 | 동일 DB 트랜잭션 롤백 검사, 외부 주소 실패 검사 | 지도용 작업자·syncStatus·재시도 API 검사는 제거. DB 실패는 전체 롤백, 주소 실패만 좌표 저장 허용으로 정책 변경 |
| #33-S13·S14 및 #44-S1·S3·S8: GPS 후보 처리 | 업로드 사전 동의·후보 검증, #33-S19·#44-S11·S12 추가 | 미동의 후보 미생성·업로드 전 GPS 제거·서버 동의 검사. 동의 UI/전처리는 직접 검사 포함 |
| #44-S6·#32-S17: 삭제 표시 행으로 늦은 쓰기 방지 | 부모 버전 검사·삭제 경합 롤백·실제 map 행 삭제, APPLIED/DUPLICATE/STALE 검증 | tombstone/deleted 필터·좌표 NOT NULL 해제 검사는 없음. 기존 DB NOT NULL을 유지하고 NONE 최초 저장에 행을 만들지 않는 경계 검사로 대체 |
| #44-S7·#32-S18: 외부 주소 조회 위치 미확정 | 저장 트랜잭션 전 주소 조회·apply 외부 호출 금지 검사 | 주소 실패는 비어 있는 주소로 진행, 조회 중 동시 수정은 저장 시 재검증·충돌 |
| media 물리 파일 삭제·검증 작업 | 기존 #33 검증·참조·삭제 재시도 검사 유지 | DB 밖 파일 I/O는 동기 지도 반영과 별개이며 삭제 작업/재시도를 제거하지 않음 |

구현 PR에서는 위 자동/직접 검사를 실제 테스트 클래스·메서드와 매핑하고, 아직 자동화하지 못한 범위를 확인 방법에 적는다. 설계 문서: [지도 1단계](map/memory-location.md), [위치 연결](map/photo-location.md), [다이어리](diary/README.md), [미디어](media/README.md).

## 산책 좌표 한도와 마지막 활동 시각 (#73)

산책 도메인과 저장소 PR(#76)의 리뷰로 좌표 개수 검사를 둘로 나눴다. 요청 하나의 크기와 상태는 `Walk.requireAcceptingPoints`가, 산책 전체의 누적 한도는 실제로 새로 쌓인 개수로 `Walk.requireCapacity`가 보고, 마지막 활동 시각은 두 검사를 통과한 뒤에 `Walk.markPointsReceived`로만 바꾼다. 아래는 이 변경으로 검증 위치가 옮겨지거나 아직 자동으로 확인하지 못하는 범위다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #73-S14: 누적 5,000개를 넘기는 요청이 거절되어도 마지막 활동 시각이 그대로 (`WalkTest`가 `acceptPoints` 하나로 확인) | `WalkTest`의 `capacityRejectionKeepsActivity`(검사 메서드가 값을 바꾸지 않고 누적 한도 거절 뒤에도 활동 시각이 그대로), `requireMethodsDoNotChangeState` | **자동으로 확인하지 않는 부분:** 한도를 넘긴 요청에서 새로 쌓은 좌표와 활동 시각 저장이 함께 롤백되는지. 서비스가 `requireCapacity`를 쌓은 뒤에 부르고 예외로 트랜잭션을 되돌리는 순서는 도메인·저장소 테스트로 확인할 수 없다 |
| #73-S14: 한 요청 101개 거절 | `WalkTest`의 `batchLimitComesFirst`, `tooLargeBatchKeepsActivity`. 빈 묶음은 `emptyBatchIsRejected` | 요청 형식 검사(`@Size`)와 400 응답은 API를 연결하는 PR에서 확인 |
| #73-S6: 한도를 채운 마지막 요청의 재전송 | `WalkTest`의 `resendAtLimitIsNotRejected`(새로 쌓인 개수 0이면 통과) | 같은 묶음을 실제로 다시 보내 204를 받고 좌표가 늘지 않는 요청 수준 확인은 API를 연결하는 PR |
| #73-S14: 동시 요청에서도 누적 한도를 지킴 | `WalkRowLockTest`(두 트랜잭션으로 행 잠금 확인) | 한도 직전에서 여러 요청이 동시에 와도 합계가 5,000개를 넘지 않는지는 서비스 수준 확인이 필요 |

좌표 쌓기 API PR(#73 3단계)에서 위 "남는 확인 범위"를 `WalkPointsScenarioTest`로 실제 DB와 요청에서 확인했다. (고침 #73: 좌표 쌓기 API 연결)

- 누적 한도를 넘긴 요청 뒤에 `walk_points` 개수와 `walks.last_activity_at`이 요청 전과 같다(새 좌표와 활동 시각이 함께 롤백된다): `walkLimit`.
- 한도 직전(4,990개)에서 재전송을 섞은 묶음은 새로 쌓이는 개수로 세어 5,000개까지 쌓이고, 한도에 닿은 뒤 같은 묶음을 다시 보내면 204이며 좌표가 늘지 않는다: `resendDoesNotCountTowardsLimit`. 같은 시각의 좌표를 다른 값으로 다시 보내도 먼저 쌓인 값이 남는다: `resendKeepsFirstValue`.
- 한도 직전의 산책에 새 좌표 100개씩을 8개 요청이 동시에 보내도 하나만 쌓이고 합계는 5,000개다: `concurrentBatchesNeverExceedLimit`.
- 요청 형식(위도·경도 범위, 값 없음, 시각 형식, 빈 묶음, 101개)과 400 응답, 소유자 검사가 크기·상태 검사보다 먼저인 것(403), 끝나거나 중단된 산책의 409와 활동 시각 유지: `invalidCoordinateRejectsWholeBatch`, `malformedBodiesAreRejected`, `batchLimitPerRequest`, `onlyOwnerAddsPoints`, `notAcceptingWalks`.

자동으로 확인하지 않는 부분: 좌표를 읽는 API(날짜별 조회)는 다음 단계라서 이 테스트는 저장된 좌표를 DB에서 직접 읽는다. 요청 본문 크기의 상한(매우 큰 JSON)은 서버의 기본 설정에 맡기고 검사하지 않는다.

설계 문서: [산책로](map/walk-route.md)

## pet 삭제 거절의 애플리케이션 이동 (#72)

| 기존 검사 | 새 검사 위치 | 유지·제외 범위 |
| --- | --- | --- |
| `PetTest.recordsBlockDeletion`의 #46-S10: 기록이 있으면 도메인에서 삭제 거절·이름 보존 | `DeletePetServiceTest.recordsBlockDeletion`의 #46-S10: 가짜 기록 포트가 true이면 `PetHasRecordsException`·삭제 포트 미호출·원본 보존. false이면 삭제 호출 | 기존 `PetScenarioTest.deletePet`의 HTTP 409·원본 보존 및 정상 204·재조회 404를 유지한다. 실제 diary/question 기록 DB 연결은 검증하지 않는다. |

기록 유무를 조회한 결과에 따른 삭제 거절은 애플리케이션에서 판단한다. 기존 #46-S10 번호를 유지하며 테스트 설명에 `(고침 #72: 기록 조회에 따른 삭제 거절을 애플리케이션에서 판단)`을 표시한다. (고침 #264: `DeletePetServiceTest`를 지우고 `PetScenarioTest.deletePet`과 실제 일기·질문 답변·엽서를 넣는 `PetProfilePhotoScenarioTest`의 #130-S9가 대신한다. 아래 "question, pet" 표를 본다)

## 커뮤니티 글 목록 조건 (#21)

#83 리뷰를 반영해 목록의 `size`·`cursor` 범위 검사를 서비스에서 웹 요청(`ListPostsRequest`의 Bean Validation)으로 옮겼다. 시나리오 번호는 그대로 둔다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #21-S13 `ListPostsServiceTest.outOfRangePageIsRejected`: 서비스가 `size` 0·51, `cursor` 0을 `InvalidPostPageException`으로 거절 | `PostScenarioTest.listOutOfRange`: 같은 값을 HTTP로 보내 400 `VALIDATION`과 오류 문구 확인 | 서비스는 범위를 다시 검사하지 않는다. 웹 요청을 거치지 않고 서비스를 부르는 경로는 없다 |
| #21-S4 `ListPostsServiceTest.defaultSizeIsTwenty`: `size`가 없으면 서비스가 20개씩 읽음 | `PostScenarioTest.listWithCursor`: 첫 요청에 `size`를 보내지 않고 20개와 `nextCursor`를 받는지 확인 | 기본값은 `ListPostsRequest`가 채운다. 서비스 단위 테스트는 기본값을 보지 않는다 |

## 커뮤니티 글 동시 수정 (#21)

리뷰를 반영하면서 #21-S14의 확인 위치를 서비스·포트 호출에서 HTTP 요청으로 옮겼다. 시나리오 번호는 그대로 둔다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #21-S14 수정 중 삭제: 수정 스레드는 트랜잭션 안에서 `LoadPostPort`로 읽고 `Post.edit` 뒤 `UpdatePostPort.update`를 직접 부르고, 삭제 스레드는 그 사이에 유스케이스로 삭제를 커밋한다. 수정 쪽 예외가 `PostConcurrentModificationException`인지 확인 | `PostConcurrentUpdateTest.editAfterDeleteIsRejected`: PUT이 글을 읽은 직후 다른 스레드가 삭제를 커밋하고, PUT 응답이 409 `CONFLICT`인지와 DB에 원래 제목·본문과 `deleted_at`이 남았는지 확인 | 예외 타입은 직접 보지 않고 HTTP 응답 코드로 확인한다. 끼어드는 삭제는 HTTP가 아니라 유스케이스 호출이다 |
| #21-S14 겹친 수정: 먼저 읽은 글로 `UpdatePostPort.update`를 불러 예외 타입을 확인 | `PostConcurrentUpdateTest.laterEditIsRejected`: PUT이 글을 읽은 직후 다른 스레드가 수정을 커밋하고, PUT 응답이 409 `CONFLICT`인지와 먼저 저장된 값이 남았는지 확인 | 영속성 어댑터를 직접 부르는 검사는 `conflictKeepsCause` 하나로, 409 예외가 저장소의 충돌 예외를 cause로 남기는지만 본다(#84 리뷰). 끼어드는 수정은 HTTP가 아니라 유스케이스 호출이다 |

## 다이어리 첨부 지원 (#32, #105)

| 기존 검사 | 새 확인 위치 | 유지·제외 범위 |
| --- | --- | --- |
| `DiaryWritePolicyTest` #32-S23의 첨부 요청 일괄 거부 및 `DiaryScenarioTest.unsupported`의 attachmentIds 요청 409 | `DiaryAttachmentScenarioTest` #32-S3·S9·S10: 실제 READY 첨부 성공, JSON 누락/null/공백, 중복·소유권·아이·용도·만료·상태 검증 및 저장 실패 전체 롤백 | 첨부는 더 이상 미지원이 아니다. 기존 위치 AUTO/MANUAL 거부와 잘못된 JSON 거부는 유지한다. 가족·지도·프론트 연동은 검증하지 않는다. |
| 텍스트 전용 본문 공백 거부 | 기존 `DiaryEntryTest`의 첨부 없는 공백 거부를 유지하고, `DiaryAttachmentScenarioTest` #32-S3·S8·S9에서 첨부 전용 생성·전환·마지막 첨부 제거 거부 검사 | 본문과 첨부가 모두 없는 일기는 계속 거부한다. PATCH 생략과 명시적 null을 구분한다. |

기존 #32-S21 수정/삭제 경합 검사는 유지한다. 첨부 갱신은 같은 부모 행 잠금 뒤 ID 순서 자산 잠금으로 직렬화하며, 잠금 재조회에서 확인한 버전 충돌도 공통 409로 변환한다. 테스트를 서비스 호출 검증만으로 축소하지 않는다.


## 다이어리·질문 명칭 분리 (#32)

| 기존 검사 | 새 검사 | 변경과 남는 범위 |
| --- | --- | --- |
| frontend workspace.test.ts #12-S3 날짜당 질문 일기 1개·날짜별 질문 포트 | question-workflow.test.ts #12-S3 (고침 #32) | 날짜 해시 배정 대신 미답변 질문 유지·작성자와 배정 질문별 중복 방지·동시 저장·최초 등록시각 유지. 날짜당 1개 제한은 폐기 |
| workspace.test.ts #12-S6 스냅샷·혼합 컬렉션 필터 #12-S4 | question-workflow.test.ts #12-S6 (고침 #32), workspace.test.ts #12-S4 | 별도 저장소와 날짜 조회, 모드 전환 보존. question-workflow.test.ts #12-S4 (고침 #32)에서 같은 날짜의 일기+질문 혼합 fixture로 페이지별 정확 ID·날짜 필터의 답변 제외·조회 후 상태 불변을 복원 |
| life.test.ts #12-S10 가족 편집자가 타인 답변 수정 | life.test.ts #12-S10 및 question-workflow.test.ts #12-S10 (고침 #32) | 작성자별 수정 제한, 가족 공통 진행과 복수 답변. 실제 서버 가족 API 검증은 포함하지 않음 |
| workspace.test.ts #12-S5 손상 v1 읽기 | 기존 검사 유지 + workspace-migration.test.ts #32-S29 | v1 보존·v2 재조회·용량 실패 시 기존 기록 조회·사용자 저장 실패 보존·공간 확보 후 재이관·손상 v2 우회 금지·초기화 후 데이터 부활 방지 |
| 지도 RecordLocation 테스트 | 동일 시나리오의 DiaryLocation 테스트 | 동작 유지. DiaryNamingMigrationTest #32-S28에서 PostgreSQL 기존 행·FK·유니크·시퀀스·재실행·충돌 보존 추가 |

브라우저 저장 데모는 서버 업로드·가족 멤버십·질문 API의 완성을 뜻하지 않는다. HTTP 연동과 복수 탭의 원자적 동시성 검사는 후속 범위다.

#115 재리뷰: DB 이관은 #32-S28, 브라우저 이관은 #32-S29로 등록한다. #32-S1/S2의 기존 CRUD·인증/권한 시나리오를 변경하지 않는다. 질문의 공백 거부·활성 풀 전체 순환은 #12-S3, 완료 배정 기반 이력과 마지막 답변 삭제 후 재답변은 #12-S10 (고침 #32)에서 확인한다.

#115 추가 재리뷰: `workspace-migration.test.ts` #32-S29에 질문 풀 이관이 필요한 저장소(5MiB 한도·512바이트 여유)의 기존 회원 확인→SharedWorkspaceRepository 조회 검사를 추가했다. `life.test.ts` #32-S29에서 무변경 회원 확인은 저장 생략, 이름 변경·신규 회원은 직렬 저장함을 확인한다. 실제 AppProvider의 기존 데모 진입과 열람자/모드별 빈 질문 안내는 브라우저 직접 확인 범위이며 실행 결과는 PR에 기록한다.

## 다이어리 위치 입력·원본 저장 준비 (#32, #44)

- `DiaryScenarioTest` #32-S23은 유효한 미연동 MANUAL/AUTO의 409를 유지한다. 좌표가 없는 MANUAL처럼 형식이 잘못된 요청은 웹 입력 단계 400으로 분리했다. 오류 입력을 성공으로 무시하지 않는 기존 검증은 유지하며 위치 연결 완료로 표시하지 않는다.
- `DiaryLocationRequestTest` #44-S2/S4/S7은 JSON 생략/명시 NONE/MANUAL/AUTO·좌표/장소명·서버 필드 주입 거부와 코어 입력 보존을 검사한다. (고침 #675: `DiaryLocationRequestValuesTest`에서 이름을 바꾸고, 해석 함수 대신 웹 요청과 같은 Jackson(`StrictJson`) → Bean Validation → `DiaryLocationChange` 순서로 읽는다. 입력 목록은 그대로이고 `KEEP` 거절을 더했다) 실제 지도 입력 포트/주소 조회 호출은 아직 검사하지 않는다.
- `DiaryLocationIntentPersistenceTest` #44-S4/S13은 실제 PostgreSQL에서 위치 원본 저장·본문 수정 보존·버전 충돌·NONE 전환·미이관 NULL과 기존 핀 보존·스키마 반복 적용·double precision 왕복을 검사한다. 지도 행의 초기 백필·명시적 정정·일기 삭제와 핀의 원자성은 후속 map 연결 범위다.
- `DiaryEntryTest`와 `DiaryLocationIntentTest`는 위치 작성자와 값 불변식을 검사한다. 이 준비 작업만으로 #44-S4/S13 전체 또는 #32-S12/S16~S18을 완료 처리하지 않는다.

## 수동 위치의 실제 지도 연결 (#32, #44)

| 기존 확인 | 현재 검사 | 범위·후속 |
| --- | --- | --- |
| #32-S23의 MANUAL/AUTO 미지원 409 | DiaryScenarioTest·DiaryWritePolicyTest | 유효한 MANUAL은 실제 저장으로 전환하고 AUTO만 409 유지. 잘못된 MANUAL JSON은 400 유지 |
| #44-S4/S7/S8 준비 단계의 입력·저장 검사 | DiaryLocationScenarioTest | 실제 API 생성→핀 조회→위치만 PATCH→KEEP→NONE→삭제, 주소 TX 경계·255자·권한 응답·첨부 사전 검사. AUTO/가족/프론트는 제외 |
| #44-S6 revision·부모 경합 | DiaryLocationScenarioTest atomicApply/manualEditDeleteRace/staleReconcile | 동시 최초 삽입 APPLIED/DUPLICATE, STALE, 계약 위반, 관측 경합과 실제 핀 수정/삭제 경합·오래된 요청의 핀 부활 금지 |
| #44-S7 전체 롤백 | DiaryLocationScenarioTest rollbackCreateAndEdit/rollbackDelete/deletionJobRollback | 지도 DB 쓰기/삭제 후 실패를 주입해 부모·첨부·참조·실제 핀·물리 삭제 작업 등록을 원자적으로 취소 |
| #44-S13 미이관 상태 보존 | DiaryLocationIntentPersistenceTest | 원본 값 왕복 외 정상 핀 백필·revision 맞춤·반복 적용·초기 ID 충돌/고아 핀 보존 및 중단 추가 |
| DiaryConcurrencyTest #32-S22 첫 생성/아이 삭제의 바깥 TX latch | 동일 테스트의 SaveDiaryEntryPort spy latch | HTTP를 감싼 바깥 TX 대신 실제 DB 쓰기 내부에서 첫 INSERT 후 커밋 전 대기. 반대 실행 순서·기록/아이 보존 검사 유지 |
| DiaryAttachmentScenarioTest #32-S10 참조 획득/만료 정리의 바깥 TX latch | 동일 테스트의 DiaryMediaPort.change spy latch | 실제 참조 획득 후 DB TX 안에서 대기·만료 정리의 잠금 대기·참조/파일/작업 보존 유지 |

사전 조회로 열린 JPA 문맥은 부모·자산 잠금 후 refresh하며, 실제 저장 시 소유권·버전·상태를 다시 검사한다. 최초 연결 단계에서는 기존 실행 테스트와 경합 검사를 유지했다. 이후 미사용 포트 제거에 따른 검사 변경은 아래 대응표에 기록한다. 이전 준비 단계에서 'map 호출 미검사'로 남긴 범위 중 MANUAL/NONE은 위 테스트로 연결했다.


## 지도 입력 포트 경계와 미사용 저장 포트 정리 (#19, #44, #72)

| 기존 검사 | 현재 검사 | 자동 확인에서 빠지는 범위·이유 |
| --- | --- | --- |
| DiaryLocationPersistenceAdapterTest #19-S1/S4/S5, #44-S13의 save/load/delete | 같은 테스트의 lock/write/read/remove 및 loadInArea | 기존 포트 3개와 save/load/delete 구현을 제거했다. 왕복·수정·물리 삭제·핀 필터·출처 기본값·JPA 문맥 검사는 운영 포트로 유지 |
| #19-S1 uniquePerRecord와 ConstraintTest의 중복 생성→409 변환 | uniquePerRecord의 실제 DB 유일 제약, DiaryLocationScenarioTest.atomicApply #44-S6 | 이제 최초 삽입을 직렬화하여 APPLIED/DUPLICATE로 수렴한다. 제거한 예외의 제약 이름 대소문자 비교·409 변환은 검사하지 않음. 다른 무결성 오류 전달은 MapPersistenceFailureTest #72-S10으로 유지 |
| #19-S1 updateMissing, #19-S4 deletedLocationIsNotServedFromCache | #44-S6 mutationAndPinQueriesShareJpaContext, lockRefreshesPreviouslyReadEntity 및 경합 시나리오 | 제거된 행 ID 기반 save의 유령 ID 거절은 검사하지 않음. 운영 포트는 diaryId로 반영하며 삭제 뒤 read/핀 조회에 캐시가 남지 않는지 검사 |
| #19-S7 cannotOverwriteWithDifferentOwner | DiaryLocationTest.decidesIncomingRevision #44-S6, DiaryLocationScenarioTest.atomicApply/authorAndVersion #44-S6/S8 | 구 save의 행 ID·다른 diaryId 대조는 제거. 현재 계약의 pet/작성자 불일치 판정과 실제 포트 경합·HTTP 작성자 권한을 검사 |
| MapPinScenarioTest #19의 SaveDiaryLocationPort fixture | DiaryLocationStorePort lock/write fixture | 핀 목록 HTTP 검증 범위는 유지 |
| 내부 ID의 400 예외 검사 | GetDiaryLocationServiceTest #44-S6 | 내부 ID·관측값 계약 위반과 손상 관측값 무검증 보존을 검사. 사용자 MANUAL JSON 오류 400 검사는 기존 diary 파서·시나리오에 유지 |

DiaryLocationContractErrorTest #44-S6은 실제 전역 MVC advice에서 내부 ID·좌표 오류가 400으로 처리되지 않고 ServletException으로 컨테이너에 전파되는지 검사한다. 실제 서버의 HTTP 500 응답 본문은 이 검사 범위가 아니다.

DiaryLocationState.value()는 사용하지 않아 제거했다. 관측 상태는 원본 그대로 유지하며 새 좌표 입력만 지도 서비스에서 도메인 값으로 변환한다. HexagonalArchitectureTest.mapBoundaryUsesInputContracts #44-S6으로 기존 구조 검사를 이동했다. 기존 단일 DiaryMapAdapter 파일·DiaryLocation 이름 필터 대신 diary/adapter 전체 및 map/application/port/in 전체를 재귀 조회한다. 기존 import 검사와 도메인 타입 노출 금지를 유지하고 완전 수식 map.domain 참조도 검사한다. 이름이 다른 새 전달 타입·어댑터도 포함되며 기존 자동 확인에서 빠지는 범위는 없다. 소스 문자열 기반의 기존 저장소 검사 방식을 재사용하며 바이트코드 의존성 분석을 대체하지는 않는다. DiaryLocationPortValuesTest #44-S6은 LocationSource·입력 계약·diary 관측값의 출처 이름 집합 일치와 모든 현행 출처의 지도 경계 왕복을 검사한다. 이 정리로 AUTO/GPS·가족 공유·프론트 검증이 추가되는 것은 아니다.

## 질문·다이어리 구조 정리 (#31, #32)

| 기존 검사 | 새 검사 위치 | 유지하는 범위 |
| --- | --- | --- |
| `QuestionAnswerWriteServiceTest.pastAnswerDoesNotAdvance` (#31-S6/S9) | `CreateQuestionAnswerServiceTest.pastAnswerDoesNotAdvance` | 생성 유스케이스 분리에 따른 클래스 이름만 변경한다. 과거 회차에 다른 작성자가 답해도 현재 공통 진행을 다시 바꾸지 않는 단위 검증과 실제 가족 연동 미포함 범위를 유지한다. 삭제하거나 자동 확인에서 제외하는 시나리오는 없다. |

(고침 #31: 답변 유스케이스별 서비스 분리에 따른 기존 테스트 위치 대응)

## 프론트 구조 개편의 경계 검사 (#182)

프론트를 `features/<도메인>`의 `components`·`hooks`·`api`·`types`·`utils`로 나누고 브라우저 저장 업무를 `mocks/handlers`로 옮기면서, 계층 이름(`domain`·`application`·`adapters`)으로 검사하던 `tests/hexagonal-architecture.test.ts`를 `tests/dependency-boundaries.test.ts`로 바꿨다. 시나리오 번호는 그대로 둔다. 설계 문서: [프론트 구조 개편](frontend-structure/README.md)

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #52-S9 코어(`*/domain`·`*/application`·`lib/application`)는 React·Next·HTTP·`adapters`를 가져오지 않고 `window`·`document`·`localStorage`·`fetch`를 쓰지 않는다 | #52-S9 "기능의 api·types·utils와 lib는 React·Next·mocks를 가져오지 않는다", #52-S9 "기능의 types·utils와 기능 폴더 바로 아래 파일은 HTTP 클라이언트를 가져오지 않는다", #52-S9 "기능의 types·utils·바로 아래 파일과 lib/date·lib/application은 브라우저 전역과 fetch를 쓰지 않는다" | `adapters` 금지는 계층 폴더가 없어져 "계층 폴더가 다시 생기지 않는다" 검사로 바꿨다. HTTP 금지에서는 `ApiClient`로 세션을 만드는 `features/member/session.ts`를 뺐다. 브라우저 전역 검사에서는 `features/map/utils/naverMaps.ts`(지도 SDK), `features/postcard/utils/downloadPostcard.ts`(내려받기), `features/map/LocalActiveWalkStore.ts`(#167 확인 뒤 #200에서 제거)를 뺐다. 예외 파일이 없어지거나 더 이상 걸리지 않으면 테스트가 실패한다. `api`는 HTTP 클라이언트를 쓰는 곳이라 HTTP 금지 대상이 아니다. 옛 코어였던 브라우저 저장 업무는 `mocks/handlers`로 옮겨 `localStorage`를 쓰므로 검사하지 않는다 (고침 #182: #202 리뷰로 HTTP 금지와 `utils` 검사를 되살림) |
| #52-S9 마이페이지 화면은 `adapters/outbound`와 `lib/http`를 모른다 | #52-S9 "화면과 훅은 HTTP 클라이언트를 직접 가져오지 않는다"(모든 `features/*/components`·`hooks`와 공통 `components`) | 마이페이지만 보던 검사를 모든 화면으로 넓혔다 |
| #182 회원·반려동물 API는 react·next·mocks를 가져오지 않는다 | #52-S9 "기능의 api·types·utils와 lib는 …"(모든 `features/*/api`) | 없음 |
| (새 검사) | #182 "공통 components는 features와 mocks를 가져오지 않는다", #182 "기능 폴더에 domain·application·adapters 계층 폴더가 다시 생기지 않는다" | `import()` 호출도 경로를 모아 검사한다. 문자열을 조합해 만든 경로는 잡지 못한다 |

브라우저 저장 업무의 테스트(`workspace.test.ts`, `workspace-migration.test.ts`, `life.test.ts`, `postcard-demo.test.ts`, `question-workflow.test.ts`, `demo-questions.test.ts`)는 이번에 지우지 않고 가져오는 경로만 `mocks/handlers`로 바꿨다. 이 테스트는 이제 데모(목업)의 동작을 확인할 뿐 운영 업무 규칙의 근거가 아니다. 반려동물·일기·질문·엽서·가족·커뮤니티·관리 규칙은 각 화면을 서버 API에 연결하는 이슈(#85, #104, #129 등)에서 백엔드 시나리오 테스트로 확인하고, 그때 해당 목업 테스트를 줄인다.

커뮤니티(#104)는 가입·로그인한 회원의 화면을 글 API에 연결했지만 `life.test.ts`의 커뮤니티 테스트(#12-S8 두 개)는 줄이지 않았다. 데모 세션과 관리자 신고 화면(`AdminScreen`)이 아직 브라우저 데모 글을 쓰기 때문이다. 서버 글의 규칙은 #21의 백엔드 시나리오 테스트가 확인한다. 두 테스트는 데모 진입점 결정(#168) 뒤 데모를 정리할 때 함께 줄인다.

## 계층마다 중복된 테스트 줄이기 (#264)

HTTP+DB 시나리오 테스트가 이미 확인하는 동작을 mock 서비스·저장소 테스트에서 지운다. 요청으로 만들거나 고정하기 어려운 분기만 서비스·저장소 테스트로 남긴다. 시나리오 번호는 그대로 둔다. "자동 확인에서 빠지는 범위"에는 지운 테스트에만 있던 단언을 적는다. 대부분 mock 호출 순서·호출 생략과, 결과 값을 시나리오보다 더 정확하게 비교하던 부분이다.

### family

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `ListFamilyServiceTest` 6개(#133-S6 소유주·가족 조회, 403, 404, 가족 없음, 회원 정보 없음) | `FamilyListScenarioTest`의 `ownerAndFamilySeeList`, `ownerOnly`, `refusals`, `familyWithoutMemberRow` | 403일 때 회원 정보 포트를, 404일 때 가족 목록 포트를 부르지 않는다는 호출 생략. 소유주의 회원 정보가 없는 경우(시나리오는 가족 쪽만 만든다) |
| `CheckPetAccessServiceTest` 4개(#133-S1 OWNER·FAMILY·NONE·없는 반려동물) | `FamilyAccessScenarioTest.decidesRoleFromPetOwnerAndFamilyTable`(`role()`), 기록 가능 여부는 `PetFamilyMemberTest.onlyOwnerAndFamilyCanRecord` | 결과의 `isOwner()` 값. 소유주이거나 반려동물이 없으면 가족 테이블을 조회하지 않는다는 호출 생략 |
| `IssueInviteCodeServiceTest` 4개(#133-S2 소유주·가족 발급, 403, 404, 해시만 저장) | `FamilyInviteScenarioTest.issueInviteCode`(이번에 발급자와 해시가 응답 코드의 HMAC과 같은지 확인을 더함), `issueDeletesExpiredCodesOfSamePet`(이번에 403·404 발급은 만료 코드를 정리하지 않는지 확인을 더함) | 잠금 → 만료 코드 정리 → 저장의 호출 순서와 정리·저장이 같은 시각을 쓰는지. 403·404에서 정리 포트를 부르지 않는다는 호출 생략(시나리오는 거절 뒤 코드 행 수가 그대로인지만 본다. 정리를 부른 뒤 롤백돼도 통과한다) |
| `JoinFamilyServiceTest` 7개(#133-S3 정상 가입·입력 정리, #133-S4 없는·만료된 코드, 잠금 대기 중 만료, 소유주·가족의 409) | `FamilyInviteScenarioTest`의 `joinWithCode`, `unusableCodes`, `alreadyInDoesNotConsumeCode`, `codeExpiresWhileWaitingForLock` | 코드 조회 → 잠금 → 코드 다시 읽기 → 가족 확인 → 소비 → 저장의 호출 순서와, 해시가 아니라 확인한 코드 행 id로 소비한다는 호출 인자. 없는 코드면 잠그지 않고, 만료된 코드면 소비하지 않는다는 호출 생략 |
| `ListMyFamilyPetsServiceTest` 2개(#133-S23 가입 순서, 빈 목록) | `FamilyListScenarioTest.myFamilyPets` | 두 번째 반려동물의 태그·가입 시각 값(시나리오는 첫 줄의 형식만 본다) |

남긴 서비스 테스트: `JoinFamilyServiceTest`의 `missingSummaryIsServerError`, `petGone`, `consumedByOther`, #133-S18의 `revokedWhileWaitingForLock`·`sameHashDifferentRowAfterLock`·`codeOfOtherPetAfterLock`, `ListMyFamilyPetsServiceTest.skipsMissingPet`. 반려동물을 찾지 못하는 상태, 다른 요청이 먼저 코드를 소비한 분기(`consume=false`), 잠금을 기다리는 사이 코드가 폐기되거나 같은 해시의 다른 행으로 바뀐 분기는 요청으로 고정하기 어렵다. 시나리오의 `sameValueReissuedToOtherPetWhileWaiting`은 다른 반려동물로 다시 발급된 경우 하나만 확인한다. `sameCodeAtOnce`는 한 요청이 끝난 뒤 다른 요청이 코드 조회에서 404를 받아도 통과하므로 이 분기를 대신하지 못한다. `InviteCodesTest`와 도메인 테스트는 순수 단위 테스트라 그대로 둔다.

### map: 산책

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `GetCurrentWalkServiceTest` 4개(#167-S1 진행 중 산책과 좌표, #167-S11 좌표 없음, #167-S3 없음·5분 경계) | `WalkCurrentScenarioTest`의 #167-S1·S2·S3·S11, 5분 경계는 `WalkPersistenceAdapterTest.loadOpenWalkActiveSinceBoundaryAndEnded`와 `WalkTest.statusByLastActivity` | 진행 중 산책이 없을 때 좌표를 읽지 않는다는 호출 생략. 저장소가 경계 밖 산책을 돌려줘도 서비스가 다시 거른다는 이중 확인 |
| `ListWalksServiceTest` 3개(#73-S7 서울 날짜 구간·상태 계산, #73-S8 빈 날) | `WalkListScenarioTest`의 #73-S7(서울 0시 경계, ENDED·INTERRUPTED·IN_PROGRESS와 `endedAt`)·S8 | 여러 산책의 좌표를 한 번에 읽는다(N+1 없음)는 호출 횟수. 빈 날에 좌표 포트를 부르지 않는다는 호출 생략 |
| `WalkPersistenceAdapterTest` 14개: 없는 산책, 활동 시각 저장, 좌표 재전송·일부 겹침·기록 시각 순서·빈 좌표(#73-S4·S6), 날짜 구간·자정 넘김·구간 경계·빈 날·다른 회원과 반려동물(#73-S7·S8·S9), 진행 중 판정 기본 경우(#73-S12), 시작 날짜와 상관없는 진행 중 조회(#167-S1), 잠금 조회 | `WalkPointsScenarioTest`(#73-S3·S4·S6), `WalkListScenarioTest`(#73-S7·S8·S9), `WalkStartEndScenarioTest`(#73-S12·S13), `WalkCurrentScenarioTest`(#167-S2), `WalkRowLockTest`(#73-S14) | `loadById`·`loadByIdForUpdate`가 없는 산책에 빈 값을 주는 것(HTTP 404는 그보다 먼저 `loadOwnership`에서 난다). 단건 `loadByWalkId`의 정렬·빈 목록(시나리오는 `loadByWalkIds`와 SQL로 본다). 마지막 활동 시각의 정확한 값(시나리오는 시작 시각보다 늦은지만 본다) |

남긴 저장소 테스트는 요청으로 만들기 어려운 규칙만 확인한다. 정확한 경계값(나노초 차이), 다른 산책 id나 오래된 끝낸 시각으로 저장할 때의 거절, 영속성 컨텍스트에 엔티티를 남기지 않는 소유자 조회, 진행 중 산책이 둘인 이상한 경우, 같은 기록 시각이라도 다른 산책에는 따로 쌓이는 것이 그 대상이다.

파라미터화로 묶은 것(확인 범위는 같다):

- `WalkTest`: 끝난·중단된 산책의 활동 기록 거절 2개 → `markPointsReceivedKeepsClosedWalk`. 빈 묶음·101개 묶음 2개 → `badBatchSizeKeepsActivity`(빈 묶음의 오류 문구는 `WalkPointsScenarioTest`가 확인).
- `WalkLockTranslationTest`: JPA 연결 예외와 스프링 데이터 접근 예외 2개 → `connectionFailureIsTranslated`. 스프링 예외 쪽은 원인 보존까지 확인하게 넓어졌다.

### map: 장소

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `StartPlaceSyncServiceTest` 3개(#172-S22 접수 후 RUNNING→SUCCEEDED, 관리자 아님, NONE) | `PlaceSyncAdminScenarioTest`의 #172-S22(202·건수, 401·403, NONE). DB 역할이 회수된 ADMIN 토큰은 이번에 시작과 상태 조회 둘 다 403인지 확인하게 넓혔다 | 시작 응답이 늘 RUNNING이라는 것(시나리오는 RUNNING이나 SUCCEEDED를 허용한다)과 `finishedAt` 값. 관리자가 아니면 실행기에 아무것도 맡기지 않는다는 호출 생략 |
| `ListPlacesServiceTest` 3개(#172-S10 문자열 계약 변환, #172-S21 가장 오래된 시각, 기록 없는 종류면 null) | `PlaceListScenarioTest`의 #172-S10·S21 | 주소가 null인 장소의 응답(시나리오의 장소는 모두 주소가 있다) |
| `ResolvePlaceAddressServiceTest` 5개(#239-S1 주소와 건물 이름, #239-S2 미호출, #239-S3 못 찾음, #239-S6 없는 장소·잘못된 id) | `PlaceAddressScenarioTest`의 #239-S2·S3·S6(네이버 미호출 확인 포함) | 주소가 null인 장소에서 네이버를 부르지 않는 것(시나리오는 가려지지 않은 주소로만 본다). 서비스에 null·음수 id를 직접 넘길 때 저장소를 읽지 않는다는 호출 생략 |
| `SyncPublicDataPlacesServiceTest` 보호센터 90% 기준 3개(#172-S9: 339곳 중 2곳, 336곳 중 200곳, 336곳 중 302·303곳) | 거절 3경우는 `shelterRejectsTooFewPlaces` 파라미터 테스트로 묶었고 경우마다 저장 호출이 없는지 본다. 303곳 반영은 `shelterKeepsAtLeastNinetyPercent` | 없음 |
| `PlaceSyncPersistenceTest` 1개(#172-S4 새 관리번호 추가·종류별 건수) | `PlaceSyncAdminScenarioTest`의 첫 실행 inserted=1 | 한 종류에 여러 건을 넣고 다른 종류는 0건인지 종류별로 세는 것 |
| `PlaceSyncLockAdapterTest` 2개(#172-S22 같은 종류 배타·놓으면 다시 잡음, 다른 종류는 막지 않음) | `PlaceSyncAdminScenarioTest`의 ALREADY_RUNNING·다른 종류 진행, 끝난 뒤 재시작 | 없음 |
| `PlacePersistenceAdapterTest` 1개(#172-S10 영역 경계·영역 밖·종류 필터·없는 값 null) | `PlaceListScenarioTest`의 #172-S10(경계선 위, 영역 밖, closedDays null)·S11 | 주소·전화가 null인 행을 읽는 것 |

남긴 테스트:

- 리뷰에서 시나리오가 대신하지 못한다고 확인해 되살린 것: `StartPlaceSyncServiceTest`의 `secondStartWhileRunningIsRejected`(첫 종류가 RUNNING인 동안 다른 종류 접수), `failuresAreRecordedWithAReason`(LOCK_LOST·UNEXPECTED 실패 이유), `SyncPublicDataPlacesServiceTest`의 `reportsInsertedUpdatedDeleted`(0이 아닌 updated가 결과에 담김), `rejectsWhenAnotherRunHoldsTheLock`(잠금을 못 얻으면 받기·저장 미호출), `PlaceSyncPersistenceTest.deletesMissingOfTheSameCategoryOnly`(같은 관리번호를 가진 다른 종류의 행 보존. 시나리오는 관리번호가 서로 달라 이 회귀를 잡지 못한다).
- 동기화 안전 규칙(totalCount 불일치, 페이지 겹침, 절반·90% 기준, 잠금 해제와 연결 반환), 갱신 건수가 0이 아닌 저장(`updatesChangedFieldsOnly`), 중간 실패 롤백(`failureRollsBackEverything`)은 시나리오가 확인하지 않아 그대로 둔다.

`PlacePhoneTest`·`PlaceAddressTest`는 메서드 하나에 단언을 여러 개 모은 형태라 파라미터화하지 않았다. 바꾸면 메서드는 줄지만 실행 수가 표의 행 수만큼 늘어난다.

### map: 일기 위치

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `DiaryLocationPersistenceAdapterTest` 7개: 영역 안만, 경계선 포함, 다른 반려동물 제외(#19-S5), 다른 회원 제외(#19-S7), limit개를 오래된 순으로(#19-S6), 255자를 넘는 저장 행은 저장 데이터 오류(#19-S5), 지운 위치의 핀이 사라짐(#19-S4) | `MapPinScenarioTest`의 #19-S5·S6·S7(500개 순서와 잘림, 잘못 저장된 행의 500과 내부 정보 비노출), `DiaryLocationScenarioTest.flow`(삭제 뒤 위치 행 0개) | 서비스가 잘림 판단용으로 넘기는 501이 아닌 임의 limit(지운 테스트의 3·10)으로 저장소를 조회하는 경우. 손상된 행을 `read(id)`로 읽으면 원래 장소 이름이 보존되고 `loadInArea`가 `StoredLocationInvalidException`을 던지는 것. 삭제 직후 영역 조회를 다시 해서 핀이 없는지(흐름 테스트는 DB 행 수를 본다) |

남긴 저장소 테스트는 저장·재저장·유일 제약·출처 기본값·인덱스·JPA 컨텍스트 공유처럼 저장소만 지키는 규칙이다. `DiaryLocationTest`의 좌표 경계는 이미 파라미터 테스트라 그대로 둔다.

### diary

`DiaryQueryParametersTest.ignoresUnknownParameters` 1개만 지웠다. 이 테스트에만 있던 빈 값(`utm=`)과 중복 키(`utm=1&utm=2`)를 `DiaryArchiveScenarioTest.ignoresUnknownQueryEncoding`의 입력 목록에 더해 목록·달력 양쪽에서 확인한다. 나머지는 지우지 않았다. 하위 계층 테스트는 이관(backfill)·스키마 재적용, 목록 스냅샷 격리, 예외 변환, 웹을 거치지 않는 쓰기 정책처럼 시나리오가 확인하지 않는 내용이다. `DiaryLocationIntentPersistenceTest.persistAndPreserve`는 `DiaryLocationScenarioTest.flow`와 흐름이 같지만, 오래된 버전 저장의 충돌, 13자리 좌표의 정확한 왕복, NONE 뒤 좌표 열이 모두 null인지를 더 확인해서 남긴다.

### member

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `ChangeMemberNicknameServiceTest` 4개(#137-S4 새 태그, #137-S5 같은 닉네임은 태그 유지, #137-S7 태그 충돌 시 다시 읽어 재시도, #137-S11 세 번 충돌하면 포기) | `AccountTagScenarioTest`의 `nicknameChangeRedrawsTag`, `nicknameChangeRetriesOnTagConflict`, `givesUpAfterThreeConflictsAndKeepsMember`(실제 DB의 태그 제약으로 충돌을 만들고 닉네임·태그·변경 시각 보존까지 본다) | 같은 닉네임이면 태그 생성기와 저장을 부르지 않는다는 호출 생략(결과 태그가 그대로이고 한도를 쓰지 않는 것은 시나리오가 본다). 태그 생성기에 이전 태그를 제외값으로 넘기는 인자(시나리오는 새 태그가 이전과 다른지만 본다. 생성기의 제외 규칙은 `MemberTagGeneratorTest.neverReturnsPreviousTag`). 충돌 뒤 회원을 다시 읽고 시도마다 트랜잭션을 새로 연다는 호출 횟수 |
| `SocialLoginMemberServiceTest` 3개(#40-S1 첫 로그인 가입, #40-S3 재로그인, #40-S5 같은 이메일 409) | `SocialLoginScenarioTest`의 `firstGoogleLogin`(비밀번호 없음·USER·쿠키·소셜 계정 연결), `returningGoogleLogin`(같은 회원 id), `sameEmailAsLocalIsConflict`(이번에 대소문자만 다른 이메일로 바꿔 정규화를 확인하고, 거절된 구글 계정이 DB에 연결되지 않는지 확인을 더함) | 재로그인 때 `saveSocial`을 부르지 않는다는 호출 생략(시나리오는 같은 회원 id만 본다). 같은 이메일로 막힐 때 `saveSocial`·토큰 발급기를 부르지 않는다는 호출 생략(쿠키가 없고 소셜 계정이 없는 결과는 시나리오가 본다) |

남긴 서비스 테스트: 한도 예외가 태그 생성 전에 난다는 것(`limitPropagatesBeforeTag`. 시나리오에서는 한도와 태그 소진이 둘 다 409라 구분되지 않는다), 잘못된 닉네임과 저장소 장애의 전파, 이름 보정(`nicknameIsAdjusted`), 이메일이 바뀐 같은 계정, 이메일 없음, 빈 제공자 이름과 제공자 미호출(`unsupportedProviderIsRejected`), 동시 가입 경합, 소셜 가입의 태그 충돌 재시도.

### community

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `CreatePostServiceTest` 3개(#21-S1 저장과 id, #21-S2 잘못된 제목, #21-S3 없는 카테고리 400·숨긴 카테고리 409) | `PostScenarioTest`의 `createPost`(상세의 카테고리 이름·작성자), `createPostWithInvalidTitle`, `createPostWithInvalidCategory`(글 개수 0) | 웹을 거치지 않고 서비스에 공백 제목·null 카테고리를 직접 넘길 때의 예외 종류와 저장 미호출(HTTP의 공백 제목은 요청 DTO가 먼저 거절하고, 카테고리 시나리오는 없는 코드와 숨긴 코드만 보낸다) |
| `DeletePostServiceTest` 3개(#21-S9 작성자 삭제·다시 지우면 404, #21-S10 남의 글) | `PostScenarioTest`의 `deletePost`(204, 상세 404, 목록 제외, `deleted_at`, 다시 지우면 404), `otherMemberCannotEditOrDelete` | 남의 글 삭제에서 저장 포트를 부르지 않는다는 호출 생략(시나리오는 403과 글이 남는 결과를 본다) |
| `EditPostServiceTest` 3개(#21-S8 작성자 수정, #21-S10 남의 글, 작성자 확인이 카테고리 확인보다 먼저) | `PostScenarioTest`의 `editPost`(고친 값·늦어진 `updatedAt`·목록 카테고리), `otherMemberCannotEditOrDelete`(없는·숨긴 카테고리를 보내도 403) | 남의 글 수정에서 갱신 포트를 부르지 않고 카테고리를 조회하지 않는다는 호출 생략(시나리오는 403과 글 보존만 본다). 수정 응답 자체의 카테고리 이름·본문·`updatedAt` 값(시나리오는 응답의 카테고리 코드·제목만 보고 나머지는 상세 GET에서 본다) |
| `ListPostsServiceTest` 2개(#21-S4 다음 페이지 커서, 마지막 페이지 null) | `PostScenarioTest.listWithCursor`(25개를 20개·5개로 나눠 받음) | `nextCursor`가 직전 페이지 마지막 글의 id와 정확히 같은지(시나리오는 숫자인지와 다음 페이지의 건수·양끝 제목을 본다). 21개를 읽는 조회 크기는 남은 `previewIsFirstHundredCharacters`가 `findPage(1L, null, 21)`로 계속 확인한다 |

남긴 서비스 테스트: 없는 글이나 지운 글을 고치는 경우(`missingPost`), 이모지가 섞인 본문의 100자 미리보기(`previewIsFirstHundredCharacters`), 목록에서 숨긴 카테고리의 409(`invalidCategory`. 시나리오의 #21-S6은 없는 카테고리의 400만 본다). 신고(#92) 쪽은 웹 계층 테스트만 있고 겹치는 시나리오 테스트가 없어 그대로 둔다.

### media, postcard

지운 테스트 없음. 하위 계층 테스트는 FFmpeg 프로세스의 시간·출력 제한, 디스크·DB 장애 주입, 심볼릭 링크 경로, 커밋 결과가 불확실할 때의 파일 보존, 외부 이미지 생성기 응답 처리, 스키마 업데이트처럼 HTTP 시나리오로 만들 수 없는 경로다. 시나리오 번호가 같아서 겹쳐 보였을 뿐 확인하는 내용은 다르다.

### question, pet

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `QuestionAdminAccessAdapterTest.currentRole`(#31-S22 현재 ADMIN만 허용, 일반 회원·없는 회원 거부) | `QuestionAdminCreateScenarioTest`의 #31-S22/S24(일반 회원·권한 회수·없는 회원 403을 실제 DB 역할로 확인) | 없음 |
| `DeletePetServiceTest` 2개(#46-S10 기록이 있으면 삭제 미호출·원본 보존, #72-S4 기록이 없으면 삭제) | `PetScenarioTest.deletePet`(409와 문구, 원본 재조회, 204와 404), 실제 일기·질문 답변·엽서가 있을 때는 `PetProfilePhotoScenarioTest`의 #130-S9 | 기록이 있으면 삭제 포트를 부르지 않는다는 호출 생략(원본이 남는 것은 시나리오가 본다). 기록이 없을 때 삭제 포트를 지정한 id로 한 번만 부르는 호출 횟수. 위 #72 절에도 대체 위치를 적었다 |

남긴 테스트: 회원 조회 장애를 권한 거부로 숨기지 않는 것(`preserveFailure`), pet 예외 전파와 소유권 예외 계약(#72-S1·S2·S8), 질문의 잠금 스냅샷과 장애 분류, 도메인 불변식, 아키텍처 경계. (고침 #469: #72-S1은 `PetExceptionPropagationTest.preservesEditAndCreateFailures`에서 수정 입력 예외와 등록 저장 장애를 각각 같은 인스턴스로 전파하는지 본다. `PetScenarioTest.domainValidationUsesCommonHandler`에서 입력 거절 응답과 등록·수정 거절 뒤 상태를 본다.)

### 프론트엔드: 지도

프론트엔드에는 위에서 다시 확인하는 계층(브라우저 E2E)이 없다. 그래서 테스트를 지우지 않고, 같은 함수나 같은 연결을 따로 확인하던 테스트를 하나로 합친다. 단언은 모두 옮겨서 빠지는 범위는 없다. 시나리오 번호로 걸러 실행할 수 있게, 번호가 같은 테스트끼리만 합친다.

| 합친 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `map-pins`의 #19-S9 "선택한 핀은 두 겹 후광" | 후광을 없앴다(#967-S5). 핀 크기와 후광이 없는 것은 같은 파일의 #967-S5 테스트가 확인한다 | 없음 |
| `map-place-search`의 #195-S10 "dispose 뒤 다른 입력으로 다시 쓸 수 있다" | 같은 파일의 #195-S10 dispose 뒤 같은 입력 테스트(새 컨트롤러로 취소 직후 다른 입력을 넣는 원래 순서를 그대로 옮김) | 없음 |
| `map-places`의 #172-S19 "목업은 명시적으로 켰을 때만 쓴다" | 같은 파일의 #172-S19 composition 테스트(`isDevelopmentMockRequested`) | 없음 |
| `walk-history`의 #73-S7 "사용 사례는 예시 옵션을 저장소에 그대로 전달한다" | 같은 파일의 #73-S7 서버·데모 출처 분기 테스트(`createMapSource().walkHistory`) | 없음 |

### 프론트엔드: family

`family-api`에서 같은 규칙을 입력 형식(숫자·문자열 id, 경계값)이나 엔드포인트만 바꿔 반복하던 테스트를 합쳤다. 단언은 모두 옮겼다.

| 합친 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| #133-S24 "숫자가 아닌 반려동물 id는 서버에 보내지 않는다", "id를 알 수 없는 회원은 내보내기 요청을 만들 수 없다" | #133-S24 "숫자가 아닌 반려동물 id나 가족 id는 서버에 보내지 않고 NOT_FOUND다"(빈 회원 id는 원래 입력 목록에 있었다) | 없음 |
| #133-S24 "가족의 나가기는 /members/me로 DELETE" | #133-S24 내보내기 요청 형식 테스트 | 없음 |
| #133-S24 "회원 id가 문자열로 와도 안전한 범위를 넘으면 믿지 않는다" | #133-S24 안전한 범위를 넘는 회원 id 테스트 | 없음 |
| #133-S23 "반려동물 id가 문자열로 와도 안전한 범위를 넘으면 목록에서 뺀다" | #133-S23 안전한 범위를 넘는 반려동물 id 테스트 | 없음 |
| #133-S24 "안전한 정수 범위의 가장 큰 id는 그대로 요청한다" | #133-S24 반올림된 반려동물 id 테스트 | 없음 |

`family-join` 6개는 화면 상태마다 확인하는 동작이 달라 그대로 둔다.

### 프론트엔드: 반려동물 관리

| 합친 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `pet-management-list`의 #85-S1 "서버에 반려동물이 없으면 빈 목록을 반환한다" | 같은 파일의 #85-S1 목록 조회 테스트 | 없음 |
| `pet-management-edit`의 #85-S8 "앞뒤 공백만 바꾼 입력은 서버의 최신 값을 덮지 않는다" | 같은 파일의 #85-S8 최신 프로필 병합 테스트(`rebaseProfileInput`) | 없음 |

화면 상태 테스트(`*-state`)는 API 테스트와 같은 시나리오 번호를 쓰지만, API는 요청·오류 변환을, 상태 테스트는 화면 상태 전환과 늦은 응답 폐기를 확인해서 겹치지 않는다. 그대로 둔다.

### 프론트엔드: 커뮤니티, 마이페이지, 의존 경계

| 합친 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `community-post-api`의 #104-S9 "서버 글이 실패해도 데모 글로 대신하지 않고 오류를 올린다" | 같은 파일의 #104-S9 가입·로그인한 계정 테스트(`selectCommunitySource`) | 없음 |
| `dependency-boundaries`의 #52-S6 "반려동물 목록 API는 조회 결과를 아이 요약으로 돌려준다" | `mypage-home`의 #52-S6 친구 수 테스트(같은 `createPetApi().listMine()`에 id 문자열 변환 단언을 더하고, 요청 URL을 `/api/v1/pets`로 정확히 비교함) | 없음 |

## 정보 지도의 안내 카드 배치를 목록 시트로 대체 (#226)

내 위치를 읽은 뒤의 안내(장소 없음, 종류를 모두 끔, 불러오기 실패)를 지도 가운데 카드에서 가까운 순 목록 시트 안으로 옮겼다. 카드 모양을 지도 높이로 정하던 `placeLayout`이 없어져 그 테스트도 함께 뺐다.

| 기존 기준 | 새 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `map-my-location.test.ts` #226-S2: 지도 높이 620px 이하는 한 줄 카드, 넘으면 큰 카드이고, 경계 양쪽에서 내 위치 점이 카드에 가려지지 않음 | `map-nearby-list.test.ts` #226-S5~S9: 시트에 보일 내용(목록·넓혀 보기·없음·잘림·조회 중·실패·종류 끔)을 값으로 확인 | 시트가 내 위치 점을 가리지 않는 것(시트 최대 높이 `calc(50% − 56px)`)은 계산 규칙이 아니라 CSS라서 자동 테스트가 없다. 브라우저에서 지도 높이 638·461·354·274px로 시트 윗면이 점 아래에 있는지 직접 확인했다(354px에서 점과 26px 간격). 아주 낮은 화면에서는 시트가 작아져 목록은 스크롤해서 본다. 실행 결과는 PR에 기록한다 |

설계 문서: [내 주변 가까운 순](map/near-me.md)

## 테스트를 쓰는 기준에 맞춘 축소 (#305)

[테스트를 쓰는 기준](testing.md#테스트를-쓰는-기준)에 맞춰 도메인별로 줄인다. 대부분은 같은 시나리오의 경우를 한 테스트에 모은 것이고 단언은 그대로 옮겼다. 지운 테스트만 아래에 묶어서 적는다. 내부 포트의 호출 생략은 적지 않는다.

### map: 산책 (95 → 69)

| 지운 묶음 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| 인코딩한 키·받지 않는 파라미터를 API마다 다시 보던 시나리오 2개(`WalkCurrentScenarioTest`, `WalkListScenarioTest`의 #167-S5·#73-S7) | `MapQueryParametersTest`의 `readsValues`·`encodingIsCheckedOnlyForAcceptedKeys`. 헤더로 채우기 금지는 `WalkListScenarioTest.requiredQueryIsNotFilledByHeaders`, API마다 대표 400은 각 `invalidQueryIsRejected` | 컨트롤러가 `MapQueryParameters`를 쓰지 않게 바뀌면 인코딩한 키를 읽는지 요청으로는 확인하지 않는다. 지도 쿼리를 읽는 API는 모두 이 클래스를 쓴다 |
| `WalkListScenarioTest.othersCannotChangeMyWalk`(#73-S9) | `WalkPointsScenarioTest.onlyOwnerAddsPoints`(403과 좌표 0개), `WalkStartEndScenarioTest.endOthersOrMissingWalk`(403과 `ended_at` 그대로) | 없음 |
| `WalkPersistenceAdapterTest`의 저장·재저장(#73-S1·S2), 여러 산책 좌표 묶기(#73-S7), 빈 조회 조건 거절(#73-S9) | `WalkStartEndScenarioTest`의 `startWalk`·`endWalk`, `WalkListScenarioTest.listsWalksStartedOnTheDay`(두 산책의 좌표를 기록 시각과 다른 순서로 섞어 넣고, 산책마다 좌표 값과 기록 시각 순서를 확인)·`daysSplitAtSeoulMidnight`(좌표 없는 산책) | `created_at`·`updated_at`이 채워지는지. `loadStartedBetween`에 null을 넘길 때의 거절(서비스가 늘 값을 넘긴다) |
| `WalkDayTest.dateIsRequired`(#73-S7) | 없음 | `new WalkDay(null)`의 거절. 웹 요청이 날짜 없이는 400으로 먼저 막는다 |

합친 테스트: 현재 산책 조회의 본문 없는 204·다른 반려동물·끝낸 뒤 204, 날짜별 조회의 다른 반려동물, 좌표 재전송과 묶음 안 중복, 산책 시작의 다른 반려동물·petId 형식, 저장소의 끝낸 시각·진행 중 판정, 잠금 변환의 분류되지 않은 예외, `WalkTest`의 소유자·활동 시각·묶음 크기·누적 한도 경계, `WalkPointTest`의 필수 값.

남긴 테스트: 동시 시작·동시 좌표 쌓기, 시작과 좌표 요청의 경합(`WalkStartPointsRaceTest`), 같은 스냅샷 읽기, 행 잠금, 5,000개 한도와 재전송, 서울 0시 경계는 하나도 지우지 않았다.

산책 API는 5개라 기본 예산은 30~35개다. HTTP+DB 테스트가 39개(시나리오 36, 경합 3)라 예산을 조금 넘는다. 동시성·경합 테스트 4개와 5,000개 한도 테스트가 따로 확인해야 하는 동작이라 남겼다.

시나리오 번호로 걸러 실행할 수 있게 번호가 같은 테스트끼리만 합친다. 처음에 `#167-S11` 테스트에 넣었던 `#167-S1`(API로 시작한 산책의 이어서 쌓은 좌표)·`#167-S5`(끝낸 뒤 204) 확인은 각 번호의 테스트로 되돌렸다. (고침 #305: 번호가 다른 확인을 한 테스트에 섞지 않는다)

### map: 추억 지도 핀·일기 위치 (62 → 38)

| 지운 묶음 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `MapPinScenarioTest`의 쿼리 형식 4개(#19-S5): 헤더로 채우기·중복 키, 인코딩한 키·받지 않는 파라미터·`1e-7`, 십진수 정밀도(`90.000000000000001`), 엄격한 숫자(`0x1p3`·`1d`·`1e999`·`+1`·`%201`·petId 0·음수·소수) | 같은 입력을 `MapQueryParametersTest`의 `duplicates`·`readsValues`·`readsCoordinates`·`invalidCoordinateFormats`·`rangeIsCheckedOnTheDecimalValue`·`invalidPetId`·`encodingIsCheckedOnlyForAcceptedKeys`가 확인한다. 헤더 금지는 `WalkListScenarioTest.requiredQueryIsNotFilledByHeaders`. 핀 API의 대표 400과 `1e-400` 대 `0`의 역전은 `MapPinScenarioTest.invalidAreaValues`에 남겼다 | 핀 API 요청으로 이 형식들을 보내 보는 확인. 핀 컨트롤러가 `MapQueryParameters`를 쓰지 않게 바뀌면 잡지 못한다 |
| `MapPinScenarioTest.emptyArea`(#19-S5) | 영역 밖 핀을 거르는 것과 `truncated=false`는 `onlyPinsInsideArea`가 본다 | 핀이 하나도 없을 때 `pins`가 빈 배열인지 |
| `CoordinateRangeTest.rangeAndMessages`(#19-S5) | 문구는 `MapPinScenarioTest.invalidAreaValues`, 경계는 `CoordinateRangeTest.bothValidationsAgree` | 범위 상수 문자열(`"-90.0"` 등) 자체의 값 |
| `DiaryLocationPersistenceAdapterTest.rejectsInvalidLimit`(#19-S6) | 없음 | `loadInArea`에 1보다 작은 limit을 넘길 때의 거절. 서비스는 늘 501을 넘긴다 |

합친 테스트: 핀 조회의 경계선 위 핀·다른 반려동물 제외, 핀 API의 영역 순서·petId 오류, 500개·501개 잘림, `MapAreaTest`의 생성·같은 점·순서, 일기 위치 저장소의 없는 기록, 장애 변환의 프로그래밍 오류, 포트 값의 enum 동기화와 왕복, 위치 조회의 계약 위반, `DiaryLocationTest`의 좌표 경계(#19-S2)와 출처·revision(#44-S6). 시나리오 번호가 같은 것끼리만 합쳤다.

남긴 테스트: 저장 행이 도메인 규칙을 어기면 500과 내부 정보 비노출, 401, 다른 회원의 핀 숨김, 회원·반려동물·영역이 없으면 빈 목록이 아니라 거절(`rejectsMissingArguments`), 유일 제약·인덱스·스키마 이관, JPA 컨텍스트 공유와 잠금 뒤 갱신.

핀 조회 API는 1개라 기본 예산은 6~7개다. 시나리오가 6개라 예산 안이다. 나머지 32개는 API가 아니라 일기가 위치를 쓰는 입력 포트, 저장소, 도메인 규칙의 테스트다.

### map: 정보 지도 장소 조회·검색·주소 (95 → 69)

| 지운 묶음 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `PlaceListScenarioTest.headersDoNotFillTheArea`(#172-S13) | 헤더 금지는 `WalkListScenarioTest.requiredQueryIsNotFilledByHeaders`. 장소 컨트롤러도 `MapQueryParameters.parse`로 쿼리 문자열만 읽는다. 받지 않는 파라미터는 `MapQueryParametersTest.encodingIsCheckedOnlyForAcceptedKeys` | 장소 API 요청으로 헤더·받지 않는 파라미터를 보내 보는 확인 |
| `PlaceListScenarioTest.truncationIsDecidedAfterRemovingOverlaps`(#172-S15) | `PlaceSelectionTest.truncationCountsAfterRemovingOverlaps`(같은 병원 300곳·미용 300곳, 100곳 겹침으로 지운 뒤 500곳이면 `truncated=false`, 겹치지 않는 미용 한 곳을 더해 501곳이면 500곳과 `truncated=true`). 장소 조회 쿼리에는 개수 제한이 없고 잘림은 `PlaceSelection`이 정한다 | 장소 조회 쿼리에 개수 제한이 생기면 겹침을 지우기 전에 잘리는지 실제 DB로 확인하지 않는다 |
| `ListPlacesServiceTest.rejectsEmptyOrUnknownCategories`(#172-S11) | 웹 요청의 종류 검사는 `PlaceListScenarioTest.invalidRequestsAreRejected`와 `MapQueryParametersTest.rejectsInvalidPlaceCategories` | 서비스에 빈 종류나 모르는 이름을 직접 넘길 때의 거절 |

합친 테스트: 장소 목록의 빈 영역·경계선 위 장소·센터 운영 정보(#172-S10), 가져온 기록 없는 이전 데이터(#172-S21), 로그인한 회원 누구나 같은 장소(#172-S14), 미용만 요청할 때(#172-S15), 네이버 어댑터의 빈 값 경우(#19-S3)와 도로명 전용 조회의 불완전한 주소(#239-S9), 검색 키 백필의 전용 스레드·두 열만 바꾸기·바꾼 것이 없을 때, 검색·주소·겹침 도메인의 같은 번호 경우, 장소 저장소의 관리번호 유일 제약. 장소 목록은 회원과 상관없는 데이터라, 정렬이 섞이는 단계에서는 그 테스트가 넣은 장소만 지우고 원래 데이터를 다시 넣었다.

남긴 테스트: 장소 검색 시나리오 8개와 주소 조회 시나리오 6개는 시나리오 번호가 모두 달라 합치지 않았다. 검색 API는 기본 예산(6~7개)을 넘는다. 주소 조회는 네이버를 부르지 않는다는 확인(#239-S2·S6)을 남겼다. `PlaceSearchKeyBackfillTest`의 LIKE 특수문자 검사는 특수문자가 든 이름을 찾는 입력(`b%c`, `a!b`)이 시나리오에 없어 남겼다. 시작할 때 다 채우면 다시 시도하지 않는 백필 검사도 다른 경로라 남겼다.

### map: 공공데이터 가져오기 (132 → 49)

[시나리오당 테스트 수](testing.md#시나리오당-테스트-수)를 처음 적용한 단계다. #172-S21을 뺀 시나리오는 모든 계층을 합쳐 기본 테스트가 2개 이하다. 2개를 넘는 테스트에는 예외 이름을 붙였다.

| 지운 묶음 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| 서비스의 결과 건수 2개: `countsReadSavedAndExcluded`(#172-S1), `shelterCountsReadSavedAndExcluded`(#172-S8) | `PlaceSyncAdminScenarioTest`의 `importsHospitals`(#172-S1)가 같은 3행으로 읽은 3·저장 1·제외 2·폐업 1·좌표 없음 1·범위 밖 0을, `importsShelters`(#172-S8)가 읽은 2·저장 1·제외 1·좌표 없음 1·폐업 0을 확인한다 | 없음 |
| 서비스 `reportsInsertedUpdatedDeleted`(#172-S4), 저장소 `deletesMissingOfTheSameCategoryOnly`(#172-S4) | `PlaceSyncAdminScenarioTest.secondRunUpdatesChangedAndDeletesMissing`. 추가 2·갱신 1·삭제 3을 서로 다른 값으로 받고, 바꿔 둔 이름이 원본 값으로 돌아오며, 다른 종류는 같은 관리번호여도 그대로인지 확인한다 | 없음 |
| `PlacePersistenceAdapterTest.sourceIdIsUniquePerCategory`(#172-S1) | 다른 종류의 같은 관리번호는 위 S4 테스트가 확인한다 | 같은 종류에 같은 관리번호를 두 번 넣을 때 DB 유일 제약이 막는지. 서비스가 관리번호로 합친 뒤 넘긴다 |
| 서비스 `fetchFailureStopsEverything`(#172-S5) | `PlaceSyncAdminScenarioTest.failedFetchLeavesPlacesUntouched`(#172-S5 [외부]: 받기 실패 뒤 FETCH_FAILED, 장소 그대로, 다음 실행을 위한 잠금 반납) | 없음 |
| 서비스의 잠금 순서 3개(`holdsTheLockAroundTheWholeRun`, `shelterHoldsTheLock`, `releasesTheLockWhenTheRunFails`)와 `rejectsWhenAnotherRunHoldsTheLock`(#172-S22) | 내부 포트의 호출 순서만 보던 테스트다. 받기 전에 잡는 것은 `lockHeldElsewhereMakesTheRunFail`(loader를 부르지 않음), 성공 뒤와 실패 뒤에 놓는 것은 `rejectsSecondStartWhileRunning`의 재시작과 `failedFetchLeavesPlacesUntouched`의 `tryAcquire`가 확인한다 | 없음 |
| 서비스 `supportsOnlyKnownCategories`, `checksAdminOnlyForManualRuns`(#172-S22) | 웹 요청의 종류 검사는 `invalidCategoryIsRejected`, 현재 관리자 검사는 `currentRoleIsCheckedAgainstTheDatabase`. 시스템(자동 실행)이 관리자 확인을 건너뛰는지는 `doesNotStoreWhenTheLockWasLost`에 단언을 더했다 | 서비스에 모르는 종류를 직접 넘길 때의 거절 |
| `StartPlaceSyncServiceTest`의 `secondStartWhileRunningIsRejected`, `failuresAreRecordedWithAReason`(#172-S22) | 같은 종류 409와 다른 종류의 시작은 `rejectsSecondStartWhileRunning`, FETCH_FAILED·ALREADY_RUNNING 이유는 `failedFetchLeavesPlacesUntouched`·`lockHeldElsewhereMakesTheRunFail` | 실패 이유 LOCK_LOST·UNEXPECTED가 상태에 남는지 |
| 스케줄러 `runsBothCategoriesInOrder`(#172-S22) | `retriesOnlyTransientFailures`가 병원→미용 순서를 단언한다 | 없음 |
| `LocalDataApiClientTest.missingRequiredFieldIsNull`(#172-S5) | 같은 클래스의 `collectsSnapshotForTheCompletenessCheck`에 별도 단계로 옮겼다 | 없음 |
| `ShelterApiClientTest.absentFieldsAreNull`(#172-S8) | 항목이 없을 때와 빈 값일 때 서비스·팩토리의 처리(좌표 없음 제외)는 같다. `syncsSheltersOnlyFromACompleteResponse`가 둘 다 확인한다 | 보호센터 응답에 항목이 아예 없을 때 null로 읽는지 |
| 팩토리의 불완전한 행 3개(`LocalDataPlaceFactoryTest.incompleteRecords`, `ShelterPlaceFactoryTest.incompleteRecordIsABug`·`isCompleteRules`) | 같은 입력(누락·공백 9가지, 공백 등록번호, 빈 이름, 한쪽 좌표만 없음)을 서비스의 `rejectsUntrustedSnapshot`(#172-S5)·`syncsSheltersOnlyFromACompleteResponse`(#172-S9)로 옮겼다 | 팩토리에 불완전한 행을 직접 넘길 때의 거절. 서비스가 먼저 거른다 |
| `ShelterPlaceFactoryTest`의 `open24hFromHours`(#172-S7), `missingCoordinateFieldsAreExcluded`(#172-S9) | HOURS 판단은 `LocalDataPlaceFactoryTest.open24h`(#172-S7), 운영 시간 문자열은 `createsShelterPlaceOrExcludes`(#172-S8), 좌표 항목 없음은 `syncsSheltersOnlyFromACompleteResponse` | 없음 |
| `KoreaTmConverterTest`의 `outOfRangeCoordinates`, `rejectsNonFinite`(#172-S3) | `LocalDataPlaceFactoryTest.outOfRangeCoordinates`가 같은 입력(-327.2/-30310.5, 0/0, NaN/Infinity)을 OUT_OF_RANGE로 확인한다 | `KoreaTmConverter`에 NaN을 직접 넘길 때의 거절 |
| `PublicDataPropertiesTest`의 `defaultsAreValid`, `rejectsOtherInvalidValues`, `invalidConfigurationFailsToBind`(#172-S5) | page-size 바인딩 실패는 `pageSizeMustBeBetweenOneAndOneHundred`(#172-S20 [경계]) | maxAttempts·연결·읽기·쉬는 시간·간격 설정 값 검사와 기본값 유효성 |

합친 테스트: 클래스마다 같은 시나리오 번호끼리 합쳤다. 단계마다 요청·간격 기록을 비우고 그 단계의 단언을 바로 확인한다. 관리자 HTTP 테스트는 시작·상태 조회(#172-S22), 병원 건수(#172-S1), 보호센터(#172-S8)를 번호마다 따로 둔다. 클라이언트의 응답 읽기 확인은 #172-S1에서 #172-S20으로 옮기고, 그 근거로 S20 시나리오에 응답 항목을 읽는 Then을 더했다.

예외 이름을 붙여 남긴 테스트: `[권한]` 401·403·토큰 역할 회수, `[동시성]` 같은 종류 409·다른 곳의 잠금·바깥 트랜잭션·잠금 잃음, `[외부]` 받기 실패·일시 오류 재시도·영구 오류·스케줄러 재시도·실서버, `[보안]` 인증키·주소 비노출, `[경계]` 한국 범위·절반·90%·page-size, `[장애]` 반영 롤백·저장소 장애 재시도·실행기 거절·잠금 연결 끊김과 해제 실패.

#172-S21은 기본 4개다. 나머지 3개가 장소 조회(3단계) 테스트라, map 1~3단계를 다시 볼 때 같이 줄인다.

### map: 산책 다시 보기 (79 → 48)

산책(#73, #167)과 저장소 장애 변환(#72-S10)을 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)로 다시 봤다. 센 클래스 안의 시나리오 20개(#73 13개, #167 6개, #72-S10) 모두 기본 테스트가 2개 이하다. 테스트 수는 산책 테스트만 셌고, `MapQueryParametersTest`에 함께 있는 장소·핀 조회 테스트(#172 2개, #19 4개)는 넣지 않았다. 2개를 넘는 테스트에는 예외 이름을 붙였다. 위 "map: 산책 (95 → 69)"에서 합친 테스트도 다시 나눴다.

| 지운 묶음 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `WalkTest`의 시작·끝내기·좌표 거절 11개(#73-S1·S2·S3·S6·S9·S14) | HTTP 테스트가 같은 경우를 확인한다. 시작은 `startWalk`(마지막 활동 시각 = 시작 시각을 더함), 끝내기는 `endWalk`·`endInterruptedWalk`, 끝났거나 중단된 산책은 `notAcceptingWalks`, 소유자는 `onlyOwnerAddsPoints`(활동 시각 그대로를 더함)·`endOthersOrMissingWalk`(끝났거나 중단된 산책의 403과 끝낸 시각 그대로를 더함), 개수는 `batchLimitPerRequest`(활동 시각 그대로, 끝난 산책에 101개면 400을 더함)·`walkLimit`, 빈 묶음 뒤 활동 시각은 `malformedBodiesAreRejected`에 더함 | `Walk` 생성의 필수 값(반려동물·작성자·시작 시각)과 `restore`의 id null 거절. `requireOwner(null)`의 거절(HTTP에서는 401로 먼저 막힌다). `requireCapacity`의 4,900+100 허용과 음수 개수 거절 |
| `WalkPointTest.of`(#73-S4) | 없음 | 좌표 생성의 산책 id·기록 시각 null 거절 |
| `WalkPersistenceAdapterTest`의 `saveRejectsDifferentIdentity`(#73-S2), `loadOwnershipReadsOnlyIdentity`(#73-S9) | 없음 | 다른 산책 id나 없는 id로 저장할 때의 거절. 소유자 조회가 엔티티를 영속성 컨텍스트에 남기지 않는지 |
| `WalkDayTest` 2개(#73-S7) | 서울 0시 경계는 `daysSplitAtSeoulMidnight`(23:59:59.999999와 0시 정각) | 윤일(2028-02-28·29)과 연말(2026-12-31)의 날짜가 빈틈 없이 이어지는지 |
| `WalkRowLockTest`(#73-S14) | 같은 행 잠금 경로를 `concurrentBatchesNeverExceedLimit`가 결과(5,000개를 넘지 않음)로 확인한다 | 잠금을 쥔 동안 다른 잠금 조회가 기다리고 커밋된 값을 읽는지를 결정적으로 보는 확인 |
| `WalkListScenarioTest.invalidQueryIsRejected`의 잘못된 쿼리 27가지(#73-S7) | 해석은 `MapQueryParametersTest.readsAndRejectsPetIdAndDate`가 같은 입력으로 확인한다(`date=` 빈 값, `petId=10.5`, 쉼표 날짜를 옮김). 요청 경로의 대표 400(`date=2026-02-30`)과 헤더로 채우기 금지는 `listsWalksStartedOnTheDay`에 남겼다 | 날짜별 조회 API로 각 잘못된 쿼리를 보내 보는 확인 |

번호를 옮긴 것:
- `WalkTest.resendAtLimitIsNotRejected`(#73-S6)는 한도에 닿은 산책의 재전송이다. S6 시나리오는 한도를 말하지 않아서, 같은 경우를 확인하는 #73-S14의 `resendDoesNotCountTowardsLimit`·`walkLimit`으로 옮기고 지웠다.
- `WalkLockTranslationTest.connectionFailureIsTranslated`는 #73-S12에서 #72-S10으로 옮겨 `postgresLockTimeoutIsTranslated`와 합쳤다. 내용이 잠금 호출의 장애 변환이라 409(S12)가 아니라 장애 변환(#72-S10)에 속한다. #72-S10의 시나리오 본문은 `docs/`에 없고, 번호는 이 대응표와 `docs/pet/exception-migration.md`에만 나온다.

합친 테스트: 클래스마다 같은 번호끼리 합쳤고, 단계마다 블록으로 나눠 다른 회원·반려동물을 쓴다. `MapPersistenceFailureTest`는 단계마다 mock을 `reset`하고, `WalkLockTranslationTest`는 같은 mock을 다시 설정할 때 `doThrow`·`doReturn`을 쓴다.

예외 이름을 붙여 남긴 테스트: `[권한]` 401·끝내기 403·좌표 403(쓰기 경로가 달라 따로), `[동시성]` 동시 시작·동시 좌표·시작과 좌표의 경합 2개·같은 스냅샷 읽기·잠금 조회의 최신 상태·끝낸 시각을 덮지 않음, `[경계]` 5분·서울 0시·좌표 범위·묶음 100개·누적 5,000개.

### map: 핀·일기 위치 다시 보기 (49 → 22)

핀 조회와 일기 위치 저장(#19, #44)을 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)로 다시 봤다. map 패키지 안의 #19·#44 테스트만 셌다. 같은 클래스의 장소 테스트(`NaverAddressAdapterTest`의 #239 5개, `MapQueryParametersTest`의 #73·#172 3개)는 넣지 않았다. map 안에서는 #19의 모든 시나리오와 #44-S6·S7·S13이 기본 테스트 2개 이하다. 2개를 넘는 테스트에는 예외 이름을 붙였다.

| 지운 묶음 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `DiaryLocationTest`의 `create`·`normalizesPlaceName`·`move`·`moveKeepsValuesOnFailure`(#19-S1·S2) | 기능 코드는 `DiaryLocation.create`·`move`를 쓰지 않고 `DiaryLocationValue`로 쓴다. 남긴 `coordinateRange`(#19-S2)와 `limitsPlaceNameLength`(#19-S1 [경계], 앞뒤 공백을 뗀 255자를 더함)를 `DiaryLocationValue`로 바꿨다. 저장소 테스트 도우미도 `create`를 거치지 않는다 | map 쪽에서 공백뿐인 장소 이름이 null이 되는지. `create`·`move` 자체(기능 코드에서 쓰지 않음) |
| `DiaryLocationTest`의 `restoreValidates`(#19-S1), `requiresOwnerIds`(#19-S7), `sourceInvariants`·`createStartsAsManualWithRevisionZero`(#44-S6) | 저장 행이 도메인 규칙을 어기면 500인지는 `MapPinScenarioTest.storedRowBreakingDomainRuleIsServerError`가 장소 이름으로 본다 | `restore`의 id null·범위 밖 좌표·출처 null·MANUAL에 자산·음수 revision 거절과 출처·revision 보존. 기능 코드는 핀의 출처·revision을 읽지 않는다 |
| `DiaryLocationTest.inputValueUsesDomainPolicy`(#44-S6) | 범위·NaN·무한대·255자는 `DiaryLocationValue`로 바꾼 `coordinateRange`·`limitsPlaceNameLength`가 본다. -0.0을 0으로 바꾸는지는 `ResolveLocationAddressServiceTest.boundaries`의 255자 정상 경우를 `resolve(-0.0, -73.5)`로 바꿔 확인한다(stub은 `0, -73.5`) | 없음 |
| `DiaryLocationPersistenceAdapterTest`의 `rejectsMissingArguments`(#19-S7), `schemaHasIndexAndConstraint`(#19-S5) | 유일 제약은 `uniquePerRecord`가 동작으로 본다. 다른 회원의 핀 숨김과 401은 `MapPinScenarioTest`가 본다 | `loadInArea`에 회원·반려동물·영역 null을 넘길 때의 거절. 핀 조회 인덱스 이름이 DB에 있는지 |
| `DiaryLocationPersistenceAdapterTest`의 `mutationAndPinQueriesShareJpaContext`(#44-S6) | API로 생성한 뒤의 핀 조회는 diary `DiaryLocationScenarioTest.flow`(#44-S4)가 본다. 수정·NONE 뒤에는 DB 행만 본다 | 한 트랜잭션 안에서 쓴 뒤 바로 핀 조회가 새 값을 읽는지. #44-S6으로 걸러 돌리면 지도 쓰기 뒤 핀 조회가 빠진다 |
| `DiaryLocationPersistenceAdapterTest.sourceColumnsAreStoredWithDefaults`(#44-S13) | 열의 NOT NULL·기본값은 `DiaryLocationSchemaUpgradeTest.upgradesLegacyTable` | 새 스키마에서 `write`로 저장한 행이 MANUAL·자산 없음·revision 0인지 |
| `DiaryLocationPortValuesTest.sourceEnumsStayInSync`(#44-S6) | MANUAL·PHOTO_EXIF 위치의 저장과 조회는 diary `DiaryLocationScenarioTest`·`DiaryAutoLocationScenarioTest`가 본다 | 지도·입력 계약·diary의 출처 enum 이름이 같은지, 출처 null 관측값의 왕복 |
| `GetDiaryLocationServiceTest.rejectsInvalidIdentityBeforeStorage`(#44-S6) | 메타데이터가 손상된 행(MANUAL에 자산, revision 999, 반려동물·작성자 불일치)의 정정·NONE·삭제는 diary `repairsAndDeletes`(#44-S13)가 본다 | 일기 ID 0·음수·null과 음수 revision 명령의 거절, 다른 일기의 관측값 거절, 좌표·장소 이름이 손상된 행(NaN·999·256자)의 관측 |
| `MapPinScenarioTest.invalidAreaValues`(#19-S5) | 요청 경로의 대표 400(값 일부·전부 없음, `minLatitude=-91`의 위도 문구, 최솟값>최댓값 문구, `1e-400` 대 `0`, petId 없음·`abc`)을 `onlyPinsInsideArea`로 옮겼다. 숫자가 아닌 값은 `MapQueryParametersTest.readsAndRejectsCoordinates`, 범위 문구는 `CoordinateRangeTest.bothValidationsAgree`, 경도 역전은 `MapAreaTest.orderBoundary` | 핀 API 요청으로 `maxLongitude=181`·`abc`·`NaN`·`Infinity`·경도 역전을 보내 보는 확인 |
| `MapAreaTest.rejectsOutOfRange`(#19-S5) | 웹 요청은 쿼리 해석이 먼저 범위를 막는다(`CoordinateRangeTest`) | `MapArea.of(double…)`에 범위 밖 값을 직접 넘길 때의 거절 |

번호를 옮기지 않고 같은 번호끼리 합친 테스트: 저장소의 저장·재저장(#19-S1), 네이버 주소의 도로명·실제 응답 모양·지번·산 지번(#19-S3, 단계마다 가짜 서버를 새로 만듦), 쿼리 해석의 좌표 읽기·숫자 아닌 값(#19-S5), 쿼리 해석의 범위·십진수 범위를 두 검사의 일치 확인으로 옮김(#19-S5 [경계]), 영역의 생성·순서·십진수 역전(#19-S5 [경계]), 스키마 이관의 백필·재적용·옛 방식 삽입(#44-S13 [이관], 첫 실행 전 열 없음, 두 실행 사이 새 행 삽입을 그대로 옮김).

예외 이름을 붙여 남긴 테스트: `[경계]` 장소 이름 255자·좌표 범위·영역 순서·서버 주소 255자, `[외부]` 키 없음(외부 요청 없음)·시간 초과, `[보안]` 저장 행 오류의 500과 내부 정보 비노출, `[동시성]` 잠금 뒤 다시 읽기, `[이관]` 옛 테이블 업데이트.

map 밖에 남은 같은 번호의 테스트는 diary 묶음에서 정리한다. #19-S5는 `GlobalExceptionHandlerTest`의 공통 예외 처리 테스트 3개(경로 변수·쿼리 형식 오류, 검증 문구)가 더 있다. 핀 API는 이 경로를 쓰지 않으며, 공통 에러 형식 시나리오가 생기면 번호를 옮긴다. #44-S6은 diary `DiaryLocationScenarioTest` 3개·`DiaryLocationContractErrorTest` 1개·`HexagonalArchitectureTest` 1개, #44-S7은 diary 6개 이상, #44-S13은 diary·media 10개다. diary `addresses`(#44-S7)의 서버 주소 256자 확인은 `ResolveLocationAddressServiceTest`의 [경계]와 같은 한도라 줄일 후보다.

### map: 장소 조회·검색·주소 다시 보기 (112 → 92)

정보 지도의 장소 가져오기·조회·검색·주소(#172, #195, #239)를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)로 다시 봤다. 백엔드의 #172·#195·#239 테스트만 셌다(같은 클래스의 #19 테스트 제외, 프론트엔드는 #264). 모든 시나리오가 기본 테스트 2개 이하다. 2개를 넘는 테스트에는 예외 이름을 붙였다. 위 공공데이터 가져오기 절에서 남긴 #172-S21 기본 4개도 여기서 2개로 줄였다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `PlaceSelectionTest.dropsUnrequestedCategories`(#172-S11) | 저장소 조회가 `category in :categories`로 거르고, 결과는 `PlaceListScenarioTest.filtersByCategories`가 본다 | 저장소가 요청하지 않은 종류를 넘겼을 때 선택 단계가 다시 거르는지 |
| `PlaceSelectionTest.truncatesAfterLimit`(#172-S12) | `PlaceListScenarioTest.truncatesAtFiveHundred`가 500·501개와 가장 먼 장소가 빠지는지 본다. 같은 거리의 id 순서는 `sortsByDistanceThenId` | 없음 |
| `ListPlacesServiceTest`(#172-S21) | 응답에 든 종류만 따지는 경우와, 장소가 없을 때 요청한 종류를 기준으로 하는 경우(병원만이면 병원 시각, 기록 없는 미용을 섞으면 null)를 `PlaceListScenarioTest.reportsWhenTheDataWasLastImported`가 본다 | 서비스가 시각 조회에 넘기는 종류 집합 자체 |
| `PlaceSearchTest.normalizesTheQuery`(#195-S2) | 검색어 정규화는 같은 규칙을 `PlaceSelectionComparableNameTest`가 고정하고(`%`가 남는 것 포함), API는 `PlaceSearchScenarioTest.ignoresSpacingAndPunctuation`이 본다 | 없음 |
| `PlaceSearchKeyBackfillFailureTest.doesNotBlockStartupWhenEverythingFails`(#195-S19) | `retriesOnItsOwnThreadAfterStartupFailureOnceTheDatabaseRecovers`가 시작 조회 실패에서 `run`이 예외 없이 돌아오는지 본다 | 없음 |

번호를 옮기지 않고 같은 번호끼리 합친 테스트: 겹치는 미용 숨기기의 거리·병원끼리·미용만 요청·이름 정규화 8쌍·다른 이름·비교할 글자 없음(#172-S15), 검색 순서의 관련도·거리·같은 거리 id(#195-S3), 검색어 길이·제어 문자(#195-S6), 검색 키 채운 뒤 검색·가져오기에서 열 유지(#195-S19), 건물 이름 붙이기 4개(#239-S1), 불완전한 도로명·세종시(#239-S9). 예외끼리 합친 것: 한국 범위의 위경도 경계·제주 서남쪽 바다(#172-S3 [경계]), 관리자 가져오기의 401·일반 회원 403·DB 역할 403(#172-S22 [권한]), 검색 키 채우기 실패의 한 행 실패·끝까지 나아감, 재시도 한도·시작 성공 뒤 재시도 없음(#195-S19 [장애], 시작 성공 경우는 따로 만든 가짜 저장소로 확인).

새로 예외 이름을 붙인 테스트: `[경계]` 겹침을 지운 뒤의 500개 판단·영역 밖 병원과의 겹침(#172-S15), 소문자로 길어지는 255자 이름(#195-S19), `[동시성]` 장소 목록과 가져온 시각의 같은 스냅샷(#172-S21), 가져오기와 채우기의 경쟁(#195-S19), `[외부]` 도로명 전용 조회의 주소 없음·서버 오류·키 없음(#239-S3), `[권한]` 주소 조회 401(#239-S6).

#172-S5(예외 6개)·S9(4개)·S22(10개)의 나머지 예외 테스트는 서로 다른 장애·외부 응답·잠금 경로라 그대로 두었다.

### member: 회원·이메일 인증·소셜 로그인 (204 → 142)

회원·이메일 인증·소셜 로그인 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)로 다시 봤다(#352). 백엔드 member 패키지의 테스트 메서드를 셌다. 시나리오 번호로 시작하는 테스트는 모든 시나리오가 기본 테스트 2개 이하다. 단언은 같은 번호의 테스트에 옮겼다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `KakaoOAuthPropertiesTest.defaultsPointToKakao`(#40-S11) | `KakaoProfileClientTest.loadsProfile`(#40-S11)은 `pawmento.oauth.kakao` 경로의 키·시크릿을 바인딩하고, 모의 서버가 카카오 토큰·사용자 정보 기본 주소로 온 요청을 확인한다. 연결 2초·읽기 3초 기본값도 본다 | 없음 |
| `MemberPersistenceTest.roundTripPreservesState`, `ChangeMemberNicknameServiceTest.invalidNicknamePropagates`(#52-S3), `limitPropagatesBeforeTag`(#52-S4) | `NicknameScenarioTest.changeNicknameOncePerMonth`(#52-S3)가 200과 내 정보에 반영된 닉네임을, `MemberTest.invalidNicknameKeepsOriginalState`(#52-S3)가 잘못된 닉네임 거절과 상태 보존을 본다. `NicknameScenarioTest.changeNicknameTwiceInSameMonth`(#52-S4)는 같은 달 409와 닉네임 보존을 본다 | 명시적으로 저장하기 전 도메인 변경이 DB에 더티 체킹되지 않는지, 닉네임·태그·변경 시각과 비밀번호 해시·가입 시각·역할·ID가 저장 뒤 도메인으로 그대로 돌아오는지 |
| `EmailVerificationTest`의 최초 생성·필수 값, `SendEmailVerificationServiceTest.firstSendSavesHashAndMailsCode`, `EmailVerificationPersistenceAdapterTest.saveAndLoad`, `VerificationCodesTest.newCodeOtherThanWithoutPrevious`(#279-S1) | `EmailVerificationSendScenarioTest.sendsCode`(#279-S1)가 대문자 이메일의 소문자 응답, 만료·다시 받기 시간, 6자리 번호 메일 한 통, 응답에 번호 없음과 DB 해시가 실제 메일 번호의 HMAC과 같은 것을 본다. `VerificationCodesTest.generatesCodesAndHashesWithDedicatedKey`(#279-S1 [보안])가 HMAC 계산값을 본다 | 이메일 앞뒤 공백, 도메인 생성에 이메일·용도·번호 해시·발송 시각이 없을 때의 거절, 생성 직후 ID 없음·발송 식별자·실패 0회와 정확한 시각. 최초 발송에서 서비스가 메일 포트에 넘긴 고정 번호·요청 시각·기기 원문, 저장 뒤 ID·실패 횟수·발송 및 만료 시각의 왕복과 다른 용도의 빈 조회, 직전 해시가 없을 때 처음 뽑은 번호를 쓰는지 |
| `SendEmailVerificationServiceTest.otherPurposesAreRejected`(#279-S1) | `EmailVerificationSendScenarioTest.invalidRequestIsRejected`(#279-S1)에 소문자 `signup`과 JSON `null`을 더했다. 잘못된 이메일·`SET_PASSWORD`·소문자 `signup`·빈 문자열·`null`은 400이고 인증 행과 메일이 생기지 않는다 | 없음 |
| `SendEmailVerificationServiceTest`의 간격 내 거절·간격 뒤 새 번호, `EmailVerificationTest`의 다시 받기 갱신·동일 해시 거절·되살리기·확인 뒤 다시 받기, `EmailVerificationPersistenceAdapterTest`의 간격 조건 갱신·빈 행, `VerificationCodesTest.newCodeOtherThanSkipsPreviousCode`(#279-S3) | `EmailVerificationSendScenarioTest.resendAfterInterval`(#279-S3)가 60초 안 409와 메일 추가 발송 없음에 해시 보존을 더하고, 간격 뒤에는 직전 번호가 다시 뽑히도록 난수를 고정하고, 재추첨한 새 번호의 메일과 그 번호의 HMAC으로 바뀐 DB 해시를 본다. `EmailVerificationConfirmScenarioTest.resendInvalidatesPreviousCode`(#279-S3)가 이전 번호 400과 새 번호 성공을 본다. `EmailVerificationTest.resendAfterSixtySeconds`(#279-S3 [경계])가 59초와 60초를, `EmailVerificationPersistenceAdapterTest.concurrentResendChangesOnce`(#279-S3 [동시성])가 저장 순간 같은 번호 해시의 거절을, `resendClearsStoredConfirmation`(#279-S3 [보안])이 다시 받기 뒤 확인 시각·토큰 삭제를 본다. 실패 횟수 초기화는 기존 `EmailVerificationConfirmScenarioTest.fiveFailuresBlockUntilResend`(#279-S6)에 있다 | 다시 받기의 도메인 동일 해시 예외, 확인을 마친 객체의 다시 받기 뒤 확인 가능 판정, 행 ID·이메일·용도 보존과 발송 식별자·정확한 발송 및 만료 시각·횟수 갱신을 직접 보는 검사. 도메인 복원 값과 음수 횟수·빈 식별자·빈 이메일·없는 시각의 거절, 저장소 직접 호출의 59초·60초 및 빈 행 갱신. |
| `EmailVerificationPersistenceAdapterTest`의 `brokenStoredRowIsStoredDataError`(#279-S3)·`brokenTokenRowIsStoredDataError`(#279-S5) | 없음 | 실패 횟수가 음수인 행, 확인 시각만 있고 토큰이 없는 행을 읽을 때 `StoredEmailVerificationInvalidException`으로 분류하는지 |
| `EmailVerificationTest.eachSendHasOwnSendId`, `SendEmailVerificationServiceTest.mailFailureDeletesThisSend`, `EmailVerificationPersistenceAdapterTest`의 `releaseOnlyMatchingSend`·`releasedCodeCannotBeConfirmed`(#279-S4) | `EmailVerificationSendScenarioTest.mailFailureAllowsImmediateRetry`(#279-S4)의 503·실패 5회·즉시 재발송에 실패한 번호를 실제로 제출한 400과 실패 직후 일일 발송 횟수 보존을 더했다. `EmailVerificationPersistenceAdapterTest.releaseDoesNotTouchNewerSend`(#279-S4 [동시성])가 뒤이어 저장된 발송의 보존을, `SendEmailVerificationServiceTest.mailFailureOnResendReleasesNewSend`(#279-S4 [장애])가 재발송의 새 식별자로 해제하는지 본다 | 같은 해시를 쓴 독립 발송의 식별자가 서로 다른지, 해제 쿼리를 직접 불러 맞지 않는 식별자의 행과 시각이 그대로인지, 해제 직후 발송 날짜가 그대로인지, 이미 읽은 해제 전 값으로 확인 저장 쿼리를 직접 불러도 거절하는지 |
| `VerificationCodesTest.sameCodeSameHash`, `EmailVerificationTest`의 확인·만료 경계·토큰 필드 되살리기, 서비스의 확인 성공, `EmailVerificationPersistenceAdapterTest`의 `tokenFieldsRoundTrip`·`confirmStoresToken`(#279-S5) | `EmailVerificationConfirmScenarioTest.rightCodeReturnsToken`(#279-S5)이 200·토큰·응답 만료 시간, DB의 확인 시각과 응답 토큰 원문의 HMAC이 DB 해시와 같은 것을 본다. `VerificationCodesTest.newTokenIsRandomUrlSafe`(#279-S5 [보안])가 토큰 형식과 무작위성을, `EmailVerificationPersistenceAdapterTest.confirmRejectsExpiredAtStore`(#279-S5 [경계])가 저장 시점의 만료를 본다 | 해시 직접 호출의 동일성·다른 번호와의 구분·공백 처리·16진수 형식, 서비스에 공백을 붙인 이메일·번호를 직접 준 입력. 도메인 확인 전후의 행 ID·번호 해시·발송 식별자와 원본 객체 보존, 정확한 확인·만료 시각, 만료 1초 전과 정각의 도메인 판정·예외, 확인 시각·토큰 해시·만료가 전부 있거나 없어야 하는 복원 규칙과 공백 토큰 거절. 확인 전후 세 필드의 저장소 왕복 및 확인 저장 뒤 실패 기록 쿼리 직접 거절 |
| `ConfirmEmailVerificationServiceTest`의 틀린 번호·없는 이메일·만료 번호·`null` 번호·미지원 용도(#279-S5) | `EmailVerificationConfirmScenarioTest.invalidCodesAndRequestsAreRejected`(#279-S5)에 틀린 번호 뒤 확인 시각 없음, 없는 이메일과 만료 번호의 `VALIDATION`, 만료 번호의 실패 횟수 0을 더했다. `SET_PASSWORD`·소문자 `signup`·빈 문자열·JSON `null` 용도도 400이고 실패 횟수가 늘지 않는다. `SET_PASSWORD`는 "지원하지 않는 인증 용도입니다." 문구도 본다 | 이미 실패 횟수가 2인 입력과 서비스에 직접 `null` 번호를 넘겨 실패로 세는 경우. HTTP는 번호가 비면 먼저 400으로 거절한다 |
| `ConfirmEmailVerificationServiceTest.fiveFailuresBlockRightCode`(#279-S6), `alreadyConfirmedIsSameError`와 `EmailVerificationTest.cannotConfirmTwice`(#279-S7) | `EmailVerificationConfirmScenarioTest.fiveFailuresBlockUntilResend`(#279-S6)에 맞는 번호를 제출한 뒤에도 실패 횟수가 5임을 더했다. `EmailVerificationConfirmScenarioTest.confirmOnlyOnce`(#279-S7)가 다시 확인할 때 400을, `EmailVerificationPersistenceAdapterTest.confirmOnlyOnce`(#279-S7)가 처음 토큰이 남는 것을 본다 | 이미 확인한 도메인 객체에 확인을 직접 요청할 때의 예외와 확인 가능 판정 |
| `SendEmailVerificationServiceTest.dailyLimitRejectsSixthSend`(#280-S1) | `EmailVerificationSendScenarioTest.dailyLimit`(#280-S1)의 여섯 번째 발송 409·메일 추가 발송 없음에 번호 해시와 발송 횟수 보존을 더했다. 날짜가 바뀌면 202이고 1회부터 센다 | 마지막 발송에서 정확히 60초가 지난 때의 여섯 번째 서비스 직접 호출. HTTP 테스트는 61초를 경과시킨다 |

같은 번호끼리 합친 테스트는 다음과 같다.

- #40-S7의 구글 사용자 정보 장애와 `access_token`·`sub` 누락은 `GoogleProfileClientTest.invalidResponsesFail`에 모았다. 제공자의 코드 거절 401과 쿠키 없음은 `SocialLoginScenarioTest.rejectedCodeIsUnauthorized`가 본다. 구글이 코드 교환을 거절하면 사용자 정보 요청이 나가지 않는 검사는 `GoogleProfileClientTest.rejectedCodeFails`에 남겼다.
- #40-S9의 지원하지 않는 제공자·`local`·코드 누락은 `SocialLoginScenarioTest.invalidLoginRequestIsBadRequest`에서 본다. 지원하지 않는 제공자는 외부 프로필 호출을 하지 않는다는 단언을 `SocialLoginMemberServiceTest.unsupportedProviderIsRejected`에 남겼다.
- #40-S11의 시크릿 미설정 시 `client_secret`을 보내지 않는 단언은 `KakaoProfileClientTest.loadsProfile`로 옮겼다. 이메일 미동의·무효·미인증은 `unusableEmailIsDropped`로 합쳤다.
- #279-S1의 `SmtpVerificationMailAdapterTest.sendsCodeMail`을 지우고, 발신자·수신자·가입 메일 제목과 본문의 실제 번호·서울 시각 마감을 `EmailVerificationSendScenarioTest.sendsCode`로 옮겼다. 실제 SMTP 어댑터의 메일을 모의 `JavaMailSender`에서 `MimeMessage`로 캡처한다. 재설정·설정 제목은 같은 테스트에서 발송 포트를 직접 불러 각각 확인한다. 전용 HMAC 키·다른 비밀키·초대 코드 키와의 구분·임시 키·6자리 형식·앞자리 0과 `ar-EG` 입력은 `VerificationCodesTest.generatesCodesAndHashesWithDedicatedKey`로 합쳤다.
- 저장소의 같은 해시 갱신 거절은 `EmailVerificationPersistenceAdapterTest.concurrentResendChangesOnce`(#279-S3), 서비스와 DB의 만료 시각 차이 및 잠금 뒤 만료 전·후는 각각 `confirmRejectsExpiredAtStore`·`confirmChecksExpiryAfterWaitingForLock`(#279-S5), 같은 발송의 순차 실패·동시 10회 실패·다섯 번 뒤 확인 저장 거절은 `concurrentFailuresStopAtFive`(#279-S6)에서 본다.
- #279-S5의 틀린 번호·없는 이메일·만료 번호·빈 번호·잘못된 이메일은 `EmailVerificationConfirmScenarioTest.invalidCodesAndRequestsAreRejected`로 모았다. #279-S9의 번호만 받고 확인하지 않은 이메일은 `EmailVerificationSignUpScenarioTest.signUpRequiresValidToken`에 옮겼다. 400과 회원이 생기지 않고 인증 행이 남는 것을 본다.
- #279-S12의 발송 5초·70초 뒤 남은 초는 `SendEmailVerificationServiceTest.secondsLeftCountFromAfterMailIsSent`로 합쳤다. 확인 저장 5초 뒤 남은 초는 `ConfirmEmailVerificationServiceTest.tokenSecondsLeftCountFromAfterStore`(#279-S12)가 본다. #280-S9의 미가입 이메일과 가입했지만 번호를 받은 적 없는 이메일은 `ConfirmEmailVerificationServiceTest.passwordResetConfirmWithoutRowLooksTheSame`에 모았다. 같은 400과 조회·실패 기록 횟수를 확인한다.

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[외부]` 구글 사용자 정보 오류와 응답 필드 누락(`GoogleProfileClientTest`, #40-S7), 카카오 코드 거절(`KakaoProfileClientTest`, #40-S7), 지원하지 않는 제공자 호출 없음(`SocialLoginMemberServiceTest`, #40-S9), 서버 수신 뒤 연결 닫기 실패(`SmtpVerificationMailAdapterTest`, #279-S4), 변경 알림 실패 뒤 204·변경 유지·경고 로그(`PasswordResetScenarioTest`, #280-S15).
- `[동시성]` 소셜 첫 로그인 저장 경합과 이메일 확인 중 선가입(`SocialLoginMemberServiceTest`, #40-S15), 닉네임 동시 변경(`MemberPersistenceTest`, #52-S4), 첫 발송과 재발송 경합에서 진 요청의 메일 미발송(`SendEmailVerificationServiceTest`, #279-S3), 발송 유일 제약·동시 재발송·이전 발송의 확인 저장 거절(#279-S3), 이전 발송 해제가 새 발송을 보존함(#279-S4), 행 잠금 대기 뒤 만료 판정(#279-S5), 실패 횟수 갱신 경합(#279-S6)은 `EmailVerificationPersistenceAdapterTest`가 본다. 확인 저장 경합에서 400은 `ConfirmEmailVerificationServiceTest`(#279-S6)가 본다.
- `[경계]` 같은 닉네임은 변경 한도를 쓰지 않음(`MemberTest`, #52-S3), 59초·60초 재발송 판정과 실패 4회·5회 확인 판정(`EmailVerificationTest`, #279-S3·S6), DB 저장 시각의 만료 판정(`EmailVerificationPersistenceAdapterTest`, #279-S5), 남은 초의 올림·버림과 서울 자정(`SendEmailVerificationServiceTest`, #279-S12·#280-S1).
- `[장애]` 저장소 장애의 닉네임 한도 오류 오인 방지(`ChangeMemberNicknameServiceTest`, #52-S3), 재발송 메일 실패 뒤 새 발송 해제(`SendEmailVerificationServiceTest`, #279-S4), 바깥 트랜잭션이 롤백돼도 실패 횟수 보존(`EmailVerificationPersistenceAdapterTest`, #279-S6).
- `[보안]` 인증번호 전용 HMAC 키와 가입 토큰 형식·무작위성(`VerificationCodesTest`, #279-S1·S5), 다시 받기 뒤 확인 시각과 토큰 삭제(`EmailVerificationPersistenceAdapterTest`, #279-S3), 가입 여부에 따른 확인 응답과 조회·기록 횟수의 차이 방지(`ConfirmEmailVerificationServiceTest`, #280-S9).

### diary: 일기·첨부·작성자·위치 (130 → 102)

일기·첨부·작성자·위치 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#397). 백엔드 diary 패키지의 테스트 메서드를 셌다. 시나리오 번호로 시작하는 테스트는 모든 시나리오가 기본 테스트 2개 이하다. 단언은 같은 번호의 테스트에 옮겼다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `DiaryEntryTest.author`(#32-S2) | `DiaryScenarioTest.access`(#32-S2)는 비소유자의 변경 거절을, `DiaryScenarioTest.originalAuthor`(#32-S2)는 타인 일기 수정 403과 DB 본문 보존을 본다 | 도메인 직접 호출의 권한 예외 타입과 호출 직후 객체의 본문 |
| `DiaryAttachmentScenarioTest.mismatchedCountDoesNotBlockReadingAndDeletion`(#32-S11) | `DiaryAttachmentScenarioTest.actualReferenceProtection`(#32-S10 #32-S11)은 목록·상세의 첨부 사용 불가와 파일 요청 409를 본다. 수정과 첫 연결 해제 때 공유 파일을 보존하고, 마지막 연결 해제에만 삭제를 예약한다 | 없음 |
| `DiaryPersistenceFailureTest.otherDiaryConstraints`(#32-S22), `DiaryPersistenceFailureTest.otherPetConstraints`(#32-S22) | `DiaryPersistenceFailureTest.petConstraintCause`(#32-S22)는 알려진 아이 삭제 제약만 충돌로 변환하고, 다른 FK·CHECK 오류는 그대로 전파하는지 본다 | 없음 |
| `DiaryWritePolicyTest.createPolicy`(#32-S23), `DiaryWritePolicyTest.editPolicy`(#32-S23) | `DiaryWritePolicyTest.writePolicy`(#32-S23)는 웹을 거치지 않은 생성·수정의 미지원 기능 거절과 저장 미호출을 본다 | 내부 접근 포트와 수정의 원본 조회 포트 미호출 |
| `DiaryArchiveScenarioTest.queryOnly`(#32-S25), `DiaryQueryParametersTest.validatesEncodedKnownKeys`(#32-S25) | `DiaryArchiveScenarioTest.malformedQueries`(#32-S25)는 필수 쿼리의 헤더·본문·바인딩 대체 거절, 생략 기본값·최대 크기, 인코딩된 키의 정상 조회와 중복·빈 값·잘못된 인코딩 400을 본다 | 파서 직접 호출의 예외 타입 |
| `DiaryListSnapshotTest.insert`(#32-S26), `DiaryListSnapshotTest.delete`(#32-S26), `DiaryListSnapshotTest.nestedInsert`(#32-S26), `DiaryListSnapshotTest.nestedDelete`(#32-S26) | `DiaryListSnapshotTest.concurrentWrites`(#32-S26)와 `DiaryListSnapshotTest.concurrentWritesInsideReadCommitted`(#32-S26)는 바깥 트랜잭션 유무에 따라 병렬 추가·삭제 중 목록과 건수가 같은 스냅샷인지 본다 | 없음 |
| `DiaryAuthorScenarioTest.snapshotsNames`(#32-S30) | `FamilyRecordingAccessScenarioTest.diaryAccess`(#32-S30/S31)는 작성자 ID·이름, 닉네임 변경 뒤 기존 일기와 새 일기의 이름, 목록 순서와 달력 건수를 본다. 두 일기가 든 목록 응답 전체에 `email`·`tag`·`role` 키가 없는지도 본다 | POST·PATCH 성공 응답의 작성자 직렬화, 조회 시 회원 조회 포트 미호출 |
| `DiaryAuthorScenarioTest.keepsDepartedAuthorsSnapshot`(#32-S30) | `FamilyRecordingAccessScenarioTest.diaryAccess`(#32-S30/S31)는 같은 일기에 대해 탈퇴한 작성자의 조회 403과 소유주의 조회 200·작성자 ID·이름 보존을 본다 | 없음 |
| `DiaryAuthorScenarioTest.missingMemberDoesNotPoisonCaller`(#32-S30) | `DiaryAuthorScenarioTest.failuresAreNotMissingMembers`(#32-S30)는 실제 회원 부재로 일기가 저장되지 않고 이관용 조회의 바깥 트랜잭션은 커밋되는지 본다 | 없음 |
| `DiaryAuthorScenarioTest.regularWritesDoNotNeedNestedConnections`(#32-S30) | `FamilyRecordingAccessScenarioTest.diaryAccess`(#32-S30/S31)는 정상 작성 시 이름 저장을 본다 | 이름 조회와 일기 저장이 같은 쓰기 트랜잭션과 PostgreSQL 연결을 사용하는지 |
| `DiaryAuthorBackfillTest.addsMissingColumn`(#32-S30) | `DiaryAuthorBackfillTest.preservesAndRepeats`(#32-S30)는 이름 열 없는 임시 테이블에 열을 추가하고 네 행을 보강하는지 본다 | 없음 |
| `DiaryAuthorBackfillTest.rejectsInvalidNames`(#32-S30) | `DiaryAuthorBackfillTest.rollsBackOnFailure`(#32-S30)는 앞 회원을 보강한 뒤 다음 회원의 이름이 비면 기존 값을 모두 보존하는지 본다 | 첫 회원의 이름부터 빈 경우 |
| `OwnerRecordDeletionScenarioTest.deletionCannotCrossPetOrAdminBoundary`(#32-S31 #31-S31) | `FamilyRecordingAccessScenarioTest.missingAndStrangers`(#32-S31/#31-S31/#33-S20)는 일기·답변에 대해 다른 아이와 없는 기록의 404, 비가족 관리자의 403, 작성자의 쿠키 조회 200과 삭제 시도 전후 원본 보존을 본다 | 없음 |
| `OwnerRecordDeletionScenarioTest.oldModeCannotBeDeleted`(#31-S31) | `OwnerRecordDeletionScenarioTest.ownerDeletesDepartedAuthorsRecords`(#32-S2/S31 #31-S12/S31 #33-S20)는 두 모드 전환 방향에서 이전 모드 타인 답변 삭제 409와 답변·첨부 관계·참조 수·삭제 작업 보존을 본다. 거절 뒤에는 현재 질문 응답 전체를 GET으로 비교한다 | 삭제 거절 직후 현재 질문을 POST로 요청하는 경로 |
| `DiaryTitleTest.rejectsControlsBeforeStripping`(#32-S35), `DiaryTitleTest.requiresTitleAndRestoresStrictly`(#32-S33/S35) | `DiaryTitleScenarioTest.rejectsInvalidTitlesBeforeSideEffects`(#32-S35)는 제어 문자·짝 없는 surrogate·무제목 입력을, `DiaryTitleScenarioTest.corruptStoredTitle`(#32-S35)은 잘못된 저장 제목과 원문 보존을 본다. 제목 필수와 기존 무제목 조회는 `DiaryTitleScenarioTest.createsAndReads`(#32-S33)와 `DiaryTitleScenarioTest.legacyTitleMustBeFilledOnEdit`(#32-S37)에서도 본다 | 도메인 생성자와 복원 메서드를 직접 호출했을 때의 반환값과 예외 타입 |
| `DiaryLocationIntentTest.rejectsInvalidCoordinates`(#44-S2) | `DiaryLocationIntentTest.preservesCoordinates`(#44-S2)는 두 축의 경계 안팎과 null·NaN·무한대 입력을 본다 | 없음 |
| `DiaryLocationRequestValuesTest.keepsSelection`(#44-S4) | `DiaryLocationScenarioTest.flow`(#44-S4)는 위치 생략·수동·해제와 동의 사진 없는 AUTO의 409를, `DiaryLocationIntentPersistenceTest.roundTripsExactCoordinates`(#44-S13)는 좌표와 부호 있는 0의 저장·조회를 본다 | 파서 결과의 내부 모드·`requiresMap()`와 부호 있는 0·서경·공백 있는 장소명을 함께 보낸 수동 JSON |
| `DiaryLocationIntentPersistenceTest.persistAndPreserve`(#44-S4) | `DiaryLocationScenarioTest.flow`(#44-S4)는 위치 변경과 본문 수정 뒤 원본·버전·핀 일치와 NONE 초기화를 본다. 오래된 수정의 핀 복원 방지는 `DiaryLocationScenarioTest.manualEditDeleteRace`(#44-S6)가 본다 | 낡은 객체를 저장 어댑터에 직접 재저장할 때의 버전 충돌 예외 타입 |
| `DiaryEntryTest.locationIntent`(#44-S4) | `DiaryLocationScenarioTest.flow`(#44-S4)는 새 일기의 NONE을, `DiaryLocationIntentPersistenceTest.backfillAndRepeat`(#44-S13)는 미이관 NULL을, `DiaryLocationScenarioTest.authorAndVersion`(#44-S8)은 타인 수정 403 뒤 원본과 핀 보존을 본다 | 위치 변경 도메인 메서드 직접 호출의 권한 예외 타입과 생성·수정 시각 |
| `DiaryLocationIntentTest.noneHasNoLocation`(#44-S4) | `DiaryLocationRequestTest.rejectsInjectedFields`(#44-S4, #675 전 이름 `DiaryLocationRequestValuesTest`)는 NONE에 좌표·장소명 주입을 거절하고, `DiaryLocationScenarioTest.flow`(#44-S4)는 NONE 전환 뒤 좌표·장소명이 제거되는지 본다 | 도메인 생성자에 null 모드나 부가 값을 직접 넘겼을 때의 예외 타입 |
| `DiaryLocationIntentPersistenceTest.corruptLocationIsServerError`(#44-S13) | `DiaryLocationScenarioTest.repairsAndDeletes`(#44-S13)는 저장된 위도 91의 조회 500과 저장 데이터 예외·원인 타입을 본다 | 저장소 직접 조회 |
| `DiaryLocationIntentPersistenceTest.preservesLegacyAndRepeat`(#44-S13), `DiaryLocationIntentPersistenceTest.refusesOrphanPin`(#44-S13) | `DiaryLocationIntentPersistenceTest.backfillAndRepeat`(#44-S13)는 반복 스키마 적용·본문 수정 뒤 미이관 값과 핀 보존을, `DiaryLocationIntentPersistenceTest.refusesInitialConflict`(#44-S13)는 부모 없는 핀을 보존하고 백필을 중단하는지 본다 | 없음 |
| `DiaryLocationIntentTest.normalizesOnlySignedZero`(#44-S13) | `DiaryLocationIntentPersistenceTest.roundTripsExactCoordinates`(#44-S13)는 양쪽 축의 부호 있는 0과 인접 위도의 정확한 구분을 본다 | 없음 |

같은 번호끼리 합친 테스트는 다음과 같다.

- #32-S11의 불일치 첨부 조회·유지 수정·마지막 연결 삭제를 `DiaryAttachmentScenarioTest.actualReferenceProtection`에 모았다.
- #32-S22의 두 저장소 제약 입력은 `DiaryPersistenceFailureTest.petConstraintCause`, #32-S23의 생성·수정 거절은 `DiaryWritePolicyTest.writePolicy`, #32-S25의 쿼리 입력은 `DiaryArchiveScenarioTest.malformedQueries`에 모았다.
- #32-S26의 병렬 추가·삭제는 바깥 트랜잭션 유무에 따라 `DiaryListSnapshotTest.concurrentWrites`와 `DiaryListSnapshotTest.concurrentWritesInsideReadCommitted`에 각각 모았다.
- #32-S30의 이름 스냅샷은 `FamilyRecordingAccessScenarioTest.diaryAccess`, 회원 부재는 `DiaryAuthorScenarioTest.failuresAreNotMissingMembers`, 이름 열 추가와 빈 이름 롤백은 각각 `DiaryAuthorBackfillTest.preservesAndRepeats`와 `DiaryAuthorBackfillTest.rollsBackOnFailure`에 옮겼다.
- #32-S31·#31-S31의 다른 아이·없는 기록·관리자 삭제 거절은 `FamilyRecordingAccessScenarioTest.missingAndStrangers`에 모았다. #31-S31의 두 방향 모드 전환 후 삭제 거절은 `OwnerRecordDeletionScenarioTest.ownerDeletesDepartedAuthorsRecords`의 별도 단계에 넣었다.
- #32-S35의 제어 문자·무제목 거절은 `DiaryTitleScenarioTest.rejectsInvalidTitlesBeforeSideEffects`, #44-S2의 허용·거절 좌표는 `DiaryLocationIntentTest.preservesCoordinates`에 모았다.
- #44-S4의 위치 모드와 저장 원본 보존은 `DiaryLocationScenarioTest.flow`에 모았다. NONE 입력 거절은 `DiaryLocationRequestValuesTest.rejectsInjectedFields`(#675 뒤 `DiaryLocationRequestTest`)에 옮겼다.
- #44-S13의 손상 원본은 `DiaryLocationScenarioTest.repairsAndDeletes`, 반복 스키마 적용·부모 없는 핀·좌표 정확 비교는 각각 `DiaryLocationIntentPersistenceTest.backfillAndRepeat`·`DiaryLocationIntentPersistenceTest.refusesInitialConflict`·`DiaryLocationIntentPersistenceTest.roundTripsExactCoordinates`에 모았다.

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[외부]` 공유 파일 보존과 마지막 참조 삭제 예약(`DiaryAttachmentScenarioTest`, #32-S11·S13), 소유주 삭제 뒤 다른 참조 보존(`OwnerRecordDeletionScenarioTest`, #32-S31·#31-S31·#33-S20), 열린 트랜잭션에서 외부 조정 차단(`DiaryLocationScenarioTest`, #44-S7).
- `[동시성]` 첨부 획득·만료 정리 경합(`DiaryAttachmentScenarioTest`, #32-S10), 버전·아이 삭제 경합(`DiaryConcurrencyTest`, #32-S21·S22), 목록 스냅샷(`DiaryListSnapshotTest`, #32-S26), 위치 정정·주소 조회 경합(`DiaryLocationScenarioTest`, #44-S6·S7), 가족 회수(`FamilyRecordingConcurrencyTest`, #32-S32·#31-S31·#33-S20), 소유주 삭제와 작성자 변경 경합(`OwnerRecordDeletionScenarioTest`, #32-S32·#31-S31).
- `[경계]` 텍스트·서울 자정(`DiaryEntryTest`, #32-S3), 큰 페이지(`DiaryListFilterTest`, #32-S7), 제목 길이(`DiaryTitleTest`, #32-S33·S35), 좌표·장소명(`DiaryLocationIntentTest`, #44-S2·S7), 좌표 왕복(`DiaryLocationIntentPersistenceTest`, #44-S13).
- `[장애]` 조회 연결 오류(`DiaryPersistenceFailureTest`, #32-S7), 첨부 롤백(`DiaryAttachmentScenarioTest`, #32-S8·S10), 이름 조회·백필 실패(`DiaryAuthorScenarioTest`, `DiaryAuthorBackfillTest`, #32-S30), 소유주 삭제 롤백(`OwnerRecordDeletionScenarioTest`, #32-S31·#31-S31), 지도 쓰기·삭제 롤백(`DiaryLocationScenarioTest`, #44-S7).
- `[이관]` 목록 인덱스 재초기화(`DiaryArchiveScenarioTest`, #32-S7), 이름 백필과 재실행(`DiaryAuthorBackfillTest`, #32-S30), 위치 백필과 충돌 중단(`DiaryLocationIntentPersistenceTest`, #44-S13).
- `[보안]` 없는 자산과 접근할 수 없는 자산의 동일 404(`DiaryAttachmentScenarioTest`, #32-S10).
- `[권한]` 소유주의 타인 일기 수정 거절(`DiaryScenarioTest`, #32-S2), 비가족·관리자 접근과 삭제 거절 및 가족 업로드 제한(`FamilyRecordingAccessScenarioTest`, #32-S31·#31-S31·#33-S20).

### question: 배정·답변·첨부·관리자 (111 → 74)

질문 배정·답변·첨부·관리자 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#447). 백엔드 question 패키지의 테스트 메서드를 셌다. #31 번호는 question 폴더 밖까지 백엔드 전체로 셌다. 시나리오 번호로 시작하는 테스트는 모든 시나리오가 기본 테스트 2개 이하다. 폴더 밖 테스트 4개에는 모두 예외 이름을 붙였다. `AttachmentJpaSchemaScenarioTest` 2개(#31-S16·S17, #32-S9)와 `DiaryAttachmentLegacySchemaTest`(#32-S28·#31-S16)에는 `[이관]`을, `QuestionProgressErrorTest.commonInternalErrorBody`(#31-S3)에는 `[보안]`을 붙였고, 이 테스트에는 내부 원인 비노출 단언도 더했다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `QuestionProgressTest.snapshotsQuestion`(#31-S2/S10) | `QuestionProgressTest.eligibleCandidates`(#31-S2/S10)가 본다 | 없음 |
| `EnsureCurrentQuestionPromptServiceTest.canonicalizesSelectedId`(#31-S2) | `CurrentQuestionPromptScenarioTest.firstAssignment`(#31-S2/S3)는 최초 배정을, `QuestionProgressTest.eligibleCandidates`(#31-S2/S10)는 후보 선택을 본다 | 선택기가 같은 ID의 새 객체를 돌려줄 때 원본 후보로 정규화하는 동작 |
| `CurrentQuestionPromptScenarioTest.concurrentFirstAssignment`(#31-S3) | `FamilyFirstQuestionScenarioTest.concurrentFamilyAssignment`(#31-S3)는 DB 잠금 대기, 201/200, 같은 회차, 행 1개를 본다 | 같은 회원의 두 요청이 `pets … for update`를 기다리는지 SQL로 직접 보는 조합 |
| `QuestionProgressPersistenceAdapterTest.missingCurrentPrompt`(#31-S3) | `QuestionProgressErrorTest.commonInternalErrorBody`(#31-S3)는 500·코드를 본다 | 리포지터리가 빈 결과를 줄 때 어댑터가 원인을 담은 저장 데이터 예외로 바꾸는 구간 |
| `QuestionAnswerTest.immutableIdentity`(#31-S5/S13) | `QuestionAnswerScenarioTest.registrationAndSnapshot`(#31-S5/S10/S13/S15)는 수정 전후 같은 상세 조회로 질문·작성자·등록일·등록 시각을 비교한다. `FamilyQuestionAnswerMutationScenarioTest.mutationsPreserveAuthorAndProgress`(#31-S8/S12/S15/S31)는 가족 수정 뒤 작성자·등록일·등록 시각을 본다 | 고정값을 쓴 도메인 직접 편집 |
| `QuestionAnswerTest.constraints`(#31-S8/S12/S14) | `QuestionAnswerScenarioTest.differentAuthor`(#31-S12)·`guards`(#31-S11/S12/S13)·`editDeletePast`(#31-S8/S9/S14)가 본다. `editDeletePast`는 HTTP로 3,000자 허용과 3,001자 생성·수정 거절을 본다 | null의 도메인 직접 검증, 잘못된 한국 날짜로 복원할 때의 예외 |
| `QuestionAnswerTest.completion`(#31-S9) | `QuestionAnswerScenarioTest.registrationAndSnapshot`(#31-S5/S10/S13/S15)·`editDeletePast`(#31-S8/S9/S14), `CreateQuestionAnswerServiceTest.pastAnswerDoesNotAdvance`(#31-S6/S9)가 본다 | 도메인 complete 재호출의 최초 시각 유지, 포인터 해제 직후 다음 순번 유지와 해제된 회차의 재완료 예외 |
| `QuestionAnswerScenarioTest.patchWithoutContentDoesNotMutate`(#31-S9/S14) | `QuestionAnswerScenarioTest.editDeletePast`(#31-S8/S9/S14)가 본다 | 없음 |
| `CurrentQuestionPromptScenarioTest.accessAndQueryValidation`(#31-S12) | `QuestionAnswerScenarioTest.guards`(#31-S11/S12/S13)가 본다 | 없음 |
| `QuestionAnswerScenarioTest.petDeletion`(#31-S12) | `QuestionAnswerScenarioTest.guards`(#31-S11/S12/S13)가 본다 | 없음 |
| `QuestionAnswerAttachmentScenarioTest.detailSuspendsOuterTransaction`(#31-S13) | `QuestionAnswerAttachmentScenarioTest.detailSnapshot`(#31-S13/S16)가 본다 | 없음 |
| `QuestionAnswerAttachmentScenarioTest.privateFiles`(#31-S18) | `QuestionAnswerAttachmentScenarioTest.privateFileAccessAndQueryScope`(#31-S13/S18)가 본다. 기존 `fileQueryScope`와 합쳤고 다른 아이로 데이터를 분리했다 | 없음 |
| `QuestionSeedScenarioTest.seedKeyConstraint`(#31-S21) | `QuestionSeedScenarioTest.initializedBeforeServerStarts`(#31-S21)가 본다 | 없음 |
| `QuestionSeedScenarioTest.corruptStoredContentIsNotInputError`(#31-S21) | `QuestionPersistenceFailureTest.classifiesStorageFailures`(#31-S21)는 같은 공백 본문의 변환·예외 분류를 본다 | PostgreSQL에 공백 본문을 직접 저장한 뒤 JPA로 읽는 구간 |
| `QuestionTest.createsQuestion`(#31-S21) | `QuestionSeedScenarioTest.initializedBeforeServerStarts`(#31-S21), `QuestionAdminCreateScenarioTest`의 `createBothModes`·`duplicateAndBoundary`(#31-S24)가 본다 | 영속화 전 ID null 도메인 단언, 한글 300자·1자 고정 입력 |
| `QuestionTest.rejectsInvalidQuestion`(#31-S21) | `QuestionAdminCreateScenarioTest`의 `rejectsInvalidBodies`·`duplicateAndBoundary`(#31-S24)는 null 모드와 본문 불변식을 본다 | null 생성 시각, 복원 시 음수 버전·역순 시각·null/0/음수 ID, 비활성 직접 복원, 한글 301자 고정 입력 |
| `QuestionAdminReadScenarioTest.actualAdminCookie`(#31-S22/#14-S8) | `QuestionAdminReadScenarioTest.routeAccess`(#31-S22/#14-S8)가 본다 | 없음 |
| `QuestionAdminReadScenarioTest.detailIgnoresOuterAdminCache`(#31-S22) | `QuestionAdminReadScenarioTest.currentRoleAndDirectCalls`(#31-S22)가 본다 | 없음 |
| `QuestionAdminCreateScenarioTest.staleOuterAdmin`(#31-S22) | `QuestionAdminCreateScenarioTest.permissions`(#31-S22/S24)가 본다 | 없음 |
| `QuestionAdminUpdateScenarioTest.staleOuterAdmin`(#31-S22/S25) | `QuestionAdminUpdateScenarioTest.permissions`(#31-S22/S25)가 본다 | 없음 |
| `QuestionAdminReadScenarioTest.literalSearch`(#31-S23) | `QuestionAdminReadScenarioTest.filtersAndPages`(#31-S23)가 본다 | 없음 |
| `QuestionAdminReadScenarioTest.invalidQueries`(#31-S23) | `QuestionAdminReadScenarioTest.filtersAndPages`(#31-S23)는 대표 요청(인코딩된 중복 키, %FF, 널 문자)을 보고, `QuestionAdminQueryTest.validatesQueriesAndDirectFilters`(#31-S23)는 나머지 조합을 본다 | 대표 요청을 뺀 오류 조합별 HTTP 상태·오류 코드 |
| `QuestionAdminQueryTest`의 `webInputErrors`·`directFilterInvariants`(#31-S23) | `QuestionAdminQueryTest.validatesQueriesAndDirectFilters`(#31-S23)가 본다 | 없음 |
| `QuestionAdminCreateScenarioTest.persistedTimestampPrecision`(#31-S24) | `QuestionAdminCreateScenarioTest.createBothModes`(#31-S24)가 본다 | 없음 |
| `QuestionAdminCreateScenarioTest.directValidation`(#31-S24) | `QuestionAdminCreateScenarioTest`의 `rejectsInvalidBodies`·`duplicateAndBoundary`(#31-S24)가 본다 | 없음 |
| `QuestionAdminCreateScenarioTest.seedPreservesNewQuestion`(#31-S24/S28) | `QuestionAdminRegressionScenarioTest.seedReapplicationPreservesAdminChanges`(#31-S28)는 새 원본을 포함한 전체 DB 행·행 수를 보고, `QuestionAdminCreateScenarioTest.createBothModes`(#31-S24)가 본다 | 새 질문을 시드 재적용 전후에 상세 입력 포트로 비교하는 구간 |
| `QuestionAdminUpdateScenarioTest`의 `updatesTogetherPreserveSeedKey`·`returnsStoredPrecision`·`noOpStillChecksVersion`(#31-S25) | `QuestionAdminUpdateScenarioTest.editAndReactivate`(#31-S25)가 본다 | 없음 |
| `QuestionAdminUpdateScenarioTest.directValidation`(#31-S25) | `QuestionAdminUpdateScenarioTest.invalidBodies`(#31-S25)가 본다 | 없음 |
| `QuestionTest.noOpDoesNotValidateReplacementTime`(#31-S25) | `QuestionAdminUpdateScenarioTest.noOpBeforeStoredCreationTime`(#31-S25)로 도메인 단언을 옮겼다 | Docker 없이 이 두 도메인 단언을 실행하는 구간 |
| `QuestionTest.editsQuestion`(#31-S25) | `QuestionAdminUpdateScenarioTest`의 `editAndReactivate`·`invalidBodies`·`noOpBeforeStoredCreationTime`(#31-S25)가 본다 | GARDEN 도메인 객체의 수정 전 불변성, 동일 값 수정의 객체 동일성, 도메인 수정 단계의 기존 버전 보존, 한글 301자·널 문자 고정 문구 |
| `QuestionTest.restorationPreservesExistingTimestamps`(#31-S27) | `QuestionTest.questionWritesShareTimePrecision`(#31-S27)가 본다 | 없음 |
| `QuestionAdminCreateScenarioTest.leavesProgressAndDiaryAlone`(#31-S29) | `QuestionAdminRegressionScenarioTest.answersStaySeparateFromDiaryAndCalendar`(#31-S29)가 본다 | 없음 |
| `QuestionAdminReadScenarioTest.noPersonalAccess`(#31-S29) | `QuestionAdminRegressionScenarioTest.adminCannotReadOrModifyPrivateAnswers`(#31-S29)가 본다 | 답변·첨부 없이 고정 ID 1로 요청하는 조합 |
| `FamilyQuestionPetAccessAdapterTest.stillChecksRealRequester`(#31-S31) | `FamilyRecordingAccessScenarioTest.missingAndStrangers`(#32-S31/#31-S31/#33-S20)는 비가족 403을 보고, `QuestionAnswerScenarioTest.guards`(#31-S11/S12/S13)는 없는 아이 404를 본다 | #31-S31 번호로 걸러 돌릴 때 없는 아이 404 확인이 빠짐 |
| `FamilyQuestionPetAccessAdapterTest.writeUsesLockedSnapshot`(#31-S31) | `diary`의 `FamilyRecordingConcurrencyTest.revocationRace`(#32-S32/#31-S31/#33-S20)는 쓰기와 가족 회수를 pet 행 잠금 순서대로 처리하고 회수 뒤 저장을 거부한다 | 쓰기 모드를 잠금 조회 결과에서 읽는 어댑터 내부 호출 순서 |

같은 번호끼리 합친 테스트는 다음과 같다.

- #31-S2/S10의 배정 문구 복사는 `QuestionProgressTest.eligibleCandidates`에 모았다. #31-S5/S13의 수정 전후 비교는 `QuestionAnswerScenarioTest.registrationAndSnapshot`의 수정 단계에 더했다.
- #31-S9/S14의 내용 없는 PATCH는 `QuestionAnswerScenarioTest.editDeletePast`에, #31-S12의 접근·쿼리 검증은 `guards`에 모았다. 반려동물 삭제 거절과 답변 삭제 뒤 삭제 성공은 `guards`에 옮겼다.
- #31-S13의 바깥 트랜잭션 상세는 `QuestionAnswerAttachmentScenarioTest.detailSnapshot`에 모았다. #31-S18의 `privateFiles`와 `fileQueryScope`는 `privateFileAccessAndQueryScope`에 모았고, 다른 아이로 데이터를 분리했다.
- #31-S21의 seed_key 유일은 `QuestionSeedScenarioTest.initializedBeforeServerStarts`에, 손상 본문의 변환·예외 분류는 `QuestionPersistenceFailureTest.classifiesStorageFailures`에 모았다.
- #31-S22의 관리자 쿠키는 `QuestionAdminReadScenarioTest.routeAccess`에, 상세의 외부 캐시는 `currentRoleAndDirectCalls`에 모았다. 등록·수정의 외부 캐시는 각각 `QuestionAdminCreateScenarioTest.permissions`와 `QuestionAdminUpdateScenarioTest.permissions`에 모았다.
- #31-S23의 문자 검색과 대표 오류 요청은 `QuestionAdminReadScenarioTest.filtersAndPages`에 모았다. 나머지 조합과 웹·직접 필터 입력은 `QuestionAdminQueryTest.validatesQueriesAndDirectFilters`에 모았다.
- #31-S24의 저장 시각과 동일 본문 등록은 `QuestionAdminCreateScenarioTest.createBothModes`에 모았다. 등록 입력 검증은 `rejectsInvalidBodies`·`duplicateAndBoundary`에 모았고 301자 거절을 더했다.
- #31-S25의 한 번에 수정·저장 정밀도·동일 값 버전 확인은 `QuestionAdminUpdateScenarioTest.editAndReactivate`에, 수정 입력 검증은 `invalidBodies`에 모았다. 생성 시각보다 앞선 동일 값의 도메인 단언은 `noOpBeforeStoredCreationTime`으로 옮겼다.
- #31-S27의 저장 시각 복원은 `QuestionTest.questionWritesShareTimePrecision`에, #31-S29의 배정·다이어리 보존은 `QuestionAdminRegressionScenarioTest.answersStaySeparateFromDiaryAndCalendar`에 모았다.

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[이관]` `QuestionSeedScenarioTest`의 `reapplicationPreservesChanges`·`modeConflictStopsStartup`(#31-S21)을 남겼다. 폴더 밖 `AttachmentJpaSchemaScenarioTest` 2개(#31-S16·S17, #32-S9)와 `DiaryAttachmentLegacySchemaTest`(#32-S28·#31-S16)도 남겼다.
- `[장애]` `QuestionSeedScenarioTest.sqlFailureRollsBackStartup`과 `QuestionPersistenceFailureTest.classifiesStorageFailures`(#31-S21), `QuestionAdminAccessAdapterTest.preserveFailure`(#31-S22), `QuestionAdminCreateScenarioTest.saveRollback`과 `QuestionPersistenceFailureTest.createFailureAndExistingRowGuard`(#31-S24), `QuestionAdminUpdateScenarioTest.rollbackAfterFlush`(#31-S25), `CurrentQuestionPromptScenarioTest.rollsBackAssignment`과 `QuestionPersistenceFailureTest.nativeLockFailurePolicy`(#31-S3), `QuestionAnswerScenarioTest`의 `invalidAuthorNameIsStoredDataFailure`(#31-S13/S14)·`rollback`(#31-S14), `QuestionAnswerAttachmentScenarioTest`의 `createRollback`(#31-S17)·`changeRollback`(#31-S17/S18)을 남겼다.
- `[동시성]` `QuestionSeedScenarioTest.concurrentInitialization`(#31-S21), `QuestionAdminReadScenarioTest.consistentSnapshot`(#31-S23), `FamilyFirstQuestionScenarioTest.concurrentFamilyAssignment`(#31-S3), `QuestionAnswerScenarioTest`의 `concurrentDuplicate`(#31-S8/S14)·`modeWinsRace`(#31-S11)·`concurrentEdit`(#31-S14), `QuestionAnswerAttachmentScenarioTest`의 `cleanupWinsRace`(#31-S17/S18)·`detailSnapshot`(#31-S13/S16), `FamilyQuestionPetAccessAdapterTest.transferBetweenOwnerReadAndFamilyCheck`(#31-S31)를 남겼다.
- `[권한]` `QuestionAdminReadScenarioTest.currentRoleAndDirectCalls`(#31-S22), `QuestionAdminCreateScenarioTest.permissions`(#31-S22/S24), `QuestionAdminUpdateScenarioTest.permissions`(#31-S22/S25), `QuestionAdminRegressionScenarioTest.adminCannotReadOrModifyPrivateAnswers`(#31-S29), `FamilyQuestionAnswerMutationScenarioTest.mutationsPreserveAuthorAndProgress`(#31-S8/S12/S15/S31), `QuestionAnswerScenarioTest.differentAuthor`(#31-S12), `QuestionAnswerAttachmentScenarioTest.privateFileAccessAndQueryScope`(#31-S13/S18)를 남겼다.
- `[보안]` `QuestionAdminReadScenarioTest.explicitResponseFields`(#31-S23)를 남겼다. 폴더 밖 `QuestionProgressErrorTest.commonInternalErrorBody`(#31-S3)에는 내부 원인 비노출 단언을 더했다.
- `[경계]` `QuestionAdminCreateScenarioTest.duplicateAndBoundary`(#31-S24), `QuestionAdminUpdateScenarioTest.noOpBeforeStoredCreationTime`(#31-S25), `QuestionAdminRegressionScenarioTest.answerTimestampsMatchStoredValuesAtMidnight`(#31-S27), `QuestionProgressTest.eligibleCandidates`(#31-S2/S10), `CurrentQuestionPromptScenarioTest.keepsUnansweredPrompt`(#31-S4/S10), `QuestionAnswerScenarioTest.history`(#31-S13), `QuestionAnswerAttachmentScenarioTest.validation`(#31-S16)을 남겼다.
- `[외부]` `QuestionAnswerAttachmentScenarioTest.actualLinksAndSharedAssets`(#31-S18)를 남겼다. `unchangedAttachmentsSkipWrites`(#31-S9/S16)에는 삭제 작업 수 단언을 더했다.

### media: 수신·저장·처리·위치 (108 → 55)

미디어 수신·저장·처리·위치 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#466). 백엔드 media 패키지의 테스트 메서드를 셌다. #33·#268·#44-S13 번호는 폴더 밖까지 백엔드 전체로 셌다. 대상 시나리오는 모두 기본 테스트 2개 이하다. 폴더 밖에서는 `CommonExceptionResponseTest`의 #33-S16 `programmingError`와 #33-S15 `multipartErrors`를 지우고, `DiaryAttachmentScenarioTest.attachmentCountLimit`(#33-S15)에 `[경계]`를 붙였다. 예외 이름은 `[장애]`를 `MediaGpsCandidateScenarioTest.candidateFailureRollsBackReady`(#33-S14), `MediaUploadScenarioTest.realParserOutputFailureRecovery`(#33-S16), `MediaPersistenceExceptionTest.classifiesDatabaseFailures`(#33-S16), `BoundedMediaProcessTest`의 `outputIoFailure`(#33-S16)·`separateTimeout`(#268-S3/S4)·`cpuKill`·`interrupt`·`timeoutCapturesCpuBeforeKill`(#268-S4), `ProcessMediaWorkServiceTest`의 `uncertainCommit`(#33-S5)·`cleanupFailure`·`retryAndPermanentFailure`(#33-S16), `UploadMediaContentServiceTest.uncertainCommit`(#33-S5)에, `[동시성]`을 `MediaGpsCandidateScenarioTest.deletionTimeoutRetriesAndFinishes`(#33-S14), `MediaUploadScenarioTest.concurrentQuota`(#33-S4), `MediaPersistenceExceptionTest.concurrentChange`(#33-S4), `ProcessMediaWorkServiceTest.staleWorkerKeepsInput`(#33-S7)에, `[보안]`을 `MultipartMediaContentTest.closeFailure`(#33-S16)에, `[이관]`을 `MediaLocationConsentPersistenceTest.legacyMigrationDoesNotGrantConsent`와 `MediaLocationConsentPersistenceTest.migratedSchemaDoesNotRunDdlWhileReaderIsOpen`(#44-S13)에, `[경계]`를 `DiaryAttachmentScenarioTest.attachmentCountLimit`(#33-S15), `MediaParserPropertiesTest.validatesBudgetBoundaries`(#268-S3), `ExifMediaLocationAdapterTest.boundedInputAndReadFailure`(#33-S13)에 붙였다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `MediaAssetTest.receive`(#33-S1) | `MediaUploadScenarioTest.receive`(#33-S1)가 3바이트 저장과 PROCESSING을 본다 | 없음 |
| `MediaUploadScenarioTest.imagesReady`(#33-S1) | `MediaUploadScenarioTest.mediaReady`(#33-S1)가 같은 PNG·JPEG·WebP의 READY·크기·미리보기·썸네일·정리·작업 완료를 본다 | 없음 |
| `MediaUploadScenarioTest.audioReady`(#33-S1) | `MediaUploadScenarioTest.mediaReady`(#33-S1)가 WebM·Ogg·M4A·MP3의 READY·AAC 서비스본 형식·재생 시간·썸네일 없음·기기 정보 비노출을 본다 | 없음 |
| `MediaUploadScenarioTest.domainRootPaths`(#33-S1) | `MediaUploadScenarioTest.mediaReady`(#33-S1)가 반환 경로의 실제 PNG 수신·상태 조회·미리보기와 잘못된 폼·경로 거부를 본다 | 없음 |
| `MediaUploadScenarioTest.retiredPlaceholderNotRouted`(#33-S1) | 해당 없음 | 폐기된 `/api/v1/records`·`/api/v1/memories` POST 404 |
| `MediaAssetTest.ownership`(#33-S2) | `MediaUploadScenarioTest.access`(#33-S2)가 다른 회원·다른 반려동물의 HTTP 403을 본다 | `requireOwner`를 직접 호출했을 때의 `MediaAccessDeniedException` 타입. HTTP의 다른 반려동물 거절은 가족 권한 검사에서도 가능 |
| `MediaAssetTest.formats`(#33-S3) | `MediaUploadScenarioTest.rejectsInvalidMedia`(#33-S3)가 같은 도메인 MIME·용도, 예외 타입, WebM의 AUDIO 분류를 본다 | 없음 |
| `MediaUploadScenarioTest.invalidSession`(#33-S3) | `MediaUploadScenarioTest.rejectsInvalidMedia`(#33-S3)가 같은 영상 신고·빈 파일·15MiB+1·미확인 동의 요청과 응답을 본다 | 없음 |
| `MediaUploadScenarioTest.staticImageContract`(#33-S3) | `MediaUploadScenarioTest.rejectsInvalidMedia`(#33-S3)가 이어 붙인 JPEG와 뒤에 1바이트가 붙은 PNG·WebP를 본다 | 없음 |
| `BoundedMediaProcessTest.invalidInput`(#33-S3) | `MediaUploadScenarioTest.rejectsInvalidMedia`(#33-S3)가 실파일 거절을 본다 | 정확히 `Invalid data found when processing input`을 출력하고 종료 1일 때의 예외·원인 |
| `FfmpegFailurePreservationTest.mapperBug`(#33-S3) | 해당 없음 | JSON 매퍼가 던진 `IllegalStateException` 인스턴스를 그대로 전달하는지 |
| `MediaAssetTest.state`(#33-S4) | `MediaUploadScenarioTest.concurrentUpload`(#33-S4)가 같은 세션 동시 업로드 202·409를 본다 | 두 번째 `begin`의 직접 예외 타입과 만료 시각에 정확히 맞춘 `begin` 거절 |
| `MediaRecoveryPolicyTest.lease`(#33-S4) | `MediaUploadScenarioTest.leaseRecovery`(#33-S4)가 임대 중 재선점 거부, 만료 후 재처리, 이전 임대 완료 거부, 시도 2회를 본다 | 도메인 `claim`의 직접 예외 타입, 만료 시각에 정확히 맞춘 재선점, 이전·새 토큰의 `owns` 반환값 |
| `VolumeMediaUploadAdapterTest.immutable`(#33-S4) | `MediaUploadScenarioTest.concurrentUpload`(#33-S4)가 같은 키의 `abc` 다음 `def`, 고정 SHA-256, 원본 바이트, 중복 삭제를 본다 | 없음 |
| `MediaRecoveryPolicyTest.restoredInvariants`(#33-S5) | 해당 없음 | 정상 PENDING·READY 복원, 회원 누락·음수 참조·검증값 없는 READY·수신 메타데이터 없는 PROCESSING 거절 |
| `MediaRecoveryPolicyTest.configurableLifetimes`(#33-S7) | `MediaUploadScenarioTest.cancellationAndExpiry`(#33-S7)가 실제 만료 정리를 본다 | 설정값 120초·7,200초의 만료 계산, 슬롯 한도 2의 직접 거절 |
| `MediaLifecyclePropertiesTest.configuredPolicy`(#33-S7) | 해당 없음 | 세션·미연결·작업 임대 시간의 `MediaPolicy` 빈 바인딩 |
| `ProcessMediaWorkServiceTest.deletionFailure`(#33-S9) | `MediaUploadScenarioTest.durableDeletionRetry`(#33-S9)가 디렉터리로 막힌 삭제, DELETING·RETRY·차단 제거 후 DELETED를 본다 | 없음 |
| `MediaAssetTest.limits`(#33-S15) | `VolumeMediaUploadAdapterTest.actualLimit`(#33-S15)가 같은 선언 경계·초과·0바이트와 예외 타입, 실제 전송 경계를 본다 | 없음 |
| `MediaUploadScenarioTest.actualOverflow`(#33-S15) | `MediaUploadScenarioTest.oneFile`(#33-S15)가 선언 3바이트·실제 15MiB+1, 413·파일 수 불변·작업 없음을 본다 | 없음 |
| `MediaUploadScenarioTest.readyDoesNotConsumeActiveQuota`(#33-S15) | `MediaUploadScenarioTest.mediaReady`(#33-S1)가 한 회원으로 7개를 차례로 올려 모두 READY가 되는지 본다 | 없음 |
| `CommonExceptionResponseTest.multipartErrors`(#33-S15) | `MediaUploadScenarioTest.oneFile`(#33-S15)가 실제 크기 초과 413을 보고, `MediaUploadScenarioTest.guardBeforeParsing`(#33-S17)가 깨진 본문 400을 보고, `CommonExceptionResponseTest.businessFailures`(#33-S2)가 저장소 오류 503과 공개 메시지를 본다 | multipart 파싱 예외를 직접 던졌을 때 413·400의 `VALIDATION`, 전체 본문에서 파서 상세와 저장소 내부 경로를 검색하는 부정 단언 |
| `MediaAssetTest.failure`(#33-S16) | `MediaUploadScenarioTest.mismatch`(#33-S16)가 선언 3·수신 2, REJECTED, 정리 플래그, 부분 파일·작업 없음을 본다 | 도메인 메서드의 직접 예외 타입과 `rejectUpload` 반환값 |
| `UploadMediaContentServiceTest.failedStorage`(#33-S16) | `MediaUploadScenarioTest.mismatch`(#33-S16)가 읽기 I/O 장애 뒤 저장소 예외, REJECTED, 정리 플래그, 파일·작업 없음을 본다 | 주입한 저장소 예외 인스턴스를 그대로 다시 던지는지 |
| `ProcessMediaWorkServiceTest.parserInfrastructureFailure`(#33-S16) | `ProcessMediaWorkServiceTest.retryAndPermanentFailure`(#33-S16)가 같은 `disk full` 예외의 재시도·거절과 삭제 없음을 보고, `MediaUploadScenarioTest.realParserOutputFailureRecovery`(#33-S16)가 실제 FFmpeg 실패 후 원본 보존을 본다 | 없음 |
| `ProcessMediaWorkServiceTest.internalFailure`(#33-S16) | `ProcessMediaWorkServiceTest.retryAndPermanentFailure`(#33-S16)가 같은 `IllegalArgumentException("invalid key")`, 삭제 없음, 재시도 불가·FAILED를 본다 | 없음 |
| `MediaRecoveryPolicyTest.retryAndPermanentFailure`(#33-S16) | `ProcessMediaWorkServiceTest.retryAndPermanentFailure`(#33-S16)가 같은 도메인 작업의 6회 RETRY·시도 횟수·FAILED·재선점 거부를 본다 | 없음 |
| `VolumeMediaUploadAdapterTest.interrupted`(#33-S16) | `MediaUploadScenarioTest.mismatch`(#33-S16)가 같은 1바이트 뒤 IOException 스트림과 부분 파일 없음을 본다 | 없음 |
| `VolumeMediaUploadAdapterTest.abandonedWorkspace`(#33-S16) | `MediaUploadScenarioTest.orphanCollection`(#33-S16)가 오래된 작업 폴더와 multipart 삭제, 심볼릭 링크 밖 파일 보존을 본다 | 없음 |
| `MediaPersistenceExceptionTest.databaseFailure`(#33-S16) | `MediaPersistenceExceptionTest.classifiesDatabaseFailures`(#33-S16)가 같은 DB 장애 변환과 원인·내부 메시지 비노출을 본다 | 없음 |
| `MediaPersistenceExceptionTest.permanentFailuresAreNotStorageOutages`(#33-S16) | `MediaPersistenceExceptionTest.classifiesDatabaseFailures`(#33-S16)가 같은 무결성·문법·호출 오류 3종과 일시 장애 3종을 본다 | 없음 |
| `MediaPersistenceExceptionTest.commitFailureClassification`(#33-S16) | `MediaPersistenceExceptionTest.classifiesDatabaseFailures`(#33-S16)가 SQLState 7개를 본다 | 없음 |
| `MediaPersistenceExceptionTest.programmingFailure`(#33-S16) | `MediaPersistenceExceptionTest.classifiesDatabaseFailures`(#33-S16)가 같은 프로그래밍 예외 인스턴스 전달을 본다 | 없음 |
| `FfmpegFailurePreservationTest.rejectedAndCleanup`(#33-S16) | `MediaUploadScenarioTest.rejectsInvalidMedia`(#33-S3)가 깨진 파일 거절을 본다 | 정리도 실패했을 때 최초 `MIME_MISMATCH`와 suppressed 정리 원인 보존 |
| `FfmpegFailurePreservationTest.readAndCleanup`(#33-S16) | 해당 없음 | 읽기와 정리가 함께 실패했을 때 첫 I/O 원인과 suppressed 정리 원인 보존 |
| `CommonExceptionResponseTest.programmingError`(#33-S16) | 해당 없음 | 전역 핸들러가 `IllegalArgumentException`을 HTTP 400으로 바꾸지 않는지 |
| `MultipartMediaContentTest.lazyOpenAndClose`(#33-S17) | `MediaUploadScenarioTest.guardBeforeParsing`(#33-S17)가 인가 전 잘못된 multipart 거부를 보고, `MultipartMediaContentTest.closeFailure`(#33-S16)가 닫기 실패를 본다 | 정상 스트림을 지연해서 열고 사용 후 닫는지에 대한 직접 단언 |
| `MediaUploadGuardFilterTest.encodedPath`(#33-S17) | `MediaUploadScenarioTest.guardBeforeParsing`(#33-S17)가 일반 업로드 경로 헤더 거절을 본다 | 경로의 ID가 `%32`일 때도 같은 가드가 적용되는지 |
| `MediaUploadGuardFilterTest.rawQueryBeforeParsing`(#33-S17) | `MediaUploadScenarioTest.guardBeforeParsing`(#33-S17)가 실제 HTTP 필터 순서를 본다 | `petId=%31`의 양의 정수 변환과 `getParameter*` 호출 없이 소유권을 확인하는 모의 요청 경로 |
| `MediaUploadGuardFilterTest.invalidPetQuery`(#33-S17) | `MediaUploadScenarioTest.guardBeforeParsing`(#33-S17)가 같은 잘못된 쿼리 7개, 400 VALIDATION·PENDING·작업 없음을 본다 | 가드의 직접 예외 타입과 `getParameter*`를 직접 호출할 때 실패시키는 모의 요청 단언 |
| `MediaUploadScenarioTest.petQueryErrorsHaveCommonBody`(#33-S17) | `MediaUploadScenarioTest.guardBeforeParsing`(#33-S17)가 쿼리 누락 생성·조회·삭제와 수신 3입력을 보고, `MediaUploadScenarioTest.petHeaderCannotSupplyQuery`(#79-S1)가 헤더·본문을 동반한 경로를 본다 | #33-S17 단독 실행에서 헤더·본문 대체값 없이 0·abc를 넣은 생성·조회·삭제와 세 입력의 미리보기·썸네일 조합 |
| `VolumeMediaUploadAdapterTest.protectedServiceFiles`(#33-S17) | `VolumeMediaUploadAdapterTest.paths`(#33-S17)가 같은 서비스본 덮어쓰기 거부·원문·심볼릭 링크와 순회 읽기 거부를 본다 | 없음 |
| `BoundedMediaProcessTest.timeout`(#33-S10) | `BoundedMediaProcessTest.enforcesParserLimits`(#33-S10)가 10초 대기, 1초 제한, TimeoutException과 4초 이내 종료를 본다 | 없음 |
| `BoundedMediaProcessTest.outputLimit`(#33-S10) | `BoundedMediaProcessTest.enforcesParserLimits`(#33-S10)가 stdout 70,000바이트와 검증 실패를 본다 | 없음 |
| `BoundedMediaProcessTest.boundedStderr`(#33-S10) | `BoundedMediaProcessTest.enforcesParserLimits`(#33-S10)가 stderr 100,000바이트와 원인 메시지 길이 제한을 본다 | 없음 |
| `MediaLocationConsentTest.grantRequiresSupportedVersion`(#33-S13) | `MediaUploadScenarioTest.versionedConsentAndDefaultNoConsent`(#33-S13)가 같은 정책 4종 거절과 허용된 동의·미동의 객체 필드 전체를 본다 | 없음 |
| `MediaLocationConsentTest.rejectsCorruptSnapshots`(#33-S13) | 해당 없음 | 정책·시각 누락, 미동의 상태의 정책 이력, 0·음수 revision을 잘못 조합한 동의 스냅샷 5종 거절 |
| `MediaLocationConsentPersistenceTest.persistsConsentWithoutSharingAcrossAssets`(#33-S13) | `MediaUploadScenarioTest.versionedConsentAndDefaultNoConsent`(#33-S13)가 v2 저장과 다른 자산 미동의를 보고, `MediaGpsCandidateScenarioTest.privateCandidatesAndSanitizedFiles`(#33-S13)가 후보 삭제를 본다 | 수신 시작·철회·수신 거절·삭제 전후 동의 필드의 JPA 왕복 |
| `MediaLocationConsentPersistenceTest.databaseRejectsIncompleteAndBlankConsent`(#33-S13) | 해당 없음 | 이전 CHECK 제약 교체, Java 공백 전수의 SQLState 23514, 탭 혼합·비분리 공백 허용, null 정책 거절 |
| `ExifMediaLocationAdapterTest.formatsAndCoordinateBoundaries`(#33-S13) | `MediaGpsCandidateScenarioTest.privateCandidatesAndSanitizedFiles`(#33-S13)가 추출기 직접 호출로 같은 3형식·2엔디안·3좌표, 오차 한도·revision·REDACTED를 본다 | 없음 |
| `ExifMediaLocationAdapterTest.invalidMetadataHasNoCandidate`(#33-S13) | `MediaGpsCandidateScenarioTest.privateCandidatesAndSanitizedFiles`(#33-S13)가 같은 3형식에서 분모 0·비정상 GPS next·GPS 필드 누락의 추출 결과 없음과 분모 0·비정상 next의 READY·후보 없음을 본다 | 동의 상태에서 참조 X, 잘못된 GPS 포인터, 순환, count 65535, 분 60, 범위 초과 좌표, 4바이트 TIFF 입력의 추출 결과와 전체 2초 상한 |
| `ExifMediaLocationAdapterTest.noConsentNeverReadsCoordinates`(#33-S13) | `MediaGpsCandidateScenarioTest.privateCandidatesAndSanitizedFiles`(#33-S13)가 추출기 직접 호출로 같은 3형식의 손상된 GPS 포인터·짧은 EXIF 예외와 사유, GPS 태그 없는 EXIF의 빈 결과를 본다 | 없음 |
| `ExifMediaLocationAdapterTest.boundedInputAndReadFailure`(#33-S13) | `ExifMediaLocationAdapterTest.boundedInputAndReadFailure`(#33-S13 [경계])가 파일·메타데이터 크기 초과, APP 중복·세그먼트 수 초과, JPEG 끝의 추가 2바이트를 본다 | 읽기 IOException 원인 보존 |
| `MediaGpsCandidateScenarioTest.unconsentedGpsIsRejected`(#33-S13) | `MediaGpsCandidateScenarioTest.privateCandidatesAndSanitizedFiles`(#33-S13)가 같은 3형식 미동의 GPS 거절, 사유·서비스본과 후보 부재를 본다 | 없음 |
| `MediaGpsCandidateScenarioTest.malformedGpsDoesNotRejectValidPixels`(#33-S13) | `MediaGpsCandidateScenarioTest.privateCandidatesAndSanitizedFiles`(#33-S13)가 같은 3형식과 분모 0·GPS next 26·MAX_VALUE 입력의 READY·후보 없음을 본다 | 없음 |
| `BoundedMediaProcessTest.avErrorIsNotASignal`(#268-S2/S4) | `MediaUploadScenarioTest.jpegEntropyCorruptionRejected`(#268-S2/S4)가 일반·음성 경로 183·187 4조합, 같은 stderr와 INVALID_MEDIA 사유를 본다 | 없음 |
| `MediaParserPropertiesTest.defaults`(#268-S3) | `BoundedMediaProcessTest.operatingSystemBudgets`(#268-S3)가 같은 컨텍스트 기본값 30·45·60과 OS CPU 25·45를 본다 | 없음 |
| `MediaParserPropertiesTest.independent`(#268-S3) | `BoundedMediaProcessTest.operatingSystemBudgets`(#268-S3)가 같은 속성 설정 3·10·20을 본다 | 없음 |
| `MediaParserPropertiesTest.invalid`(#268-S3) | `MediaParserPropertiesTest.validatesBudgetBoundaries`(#268-S3)가 기존 거절 5쌍과 경계 안의 성공 쌍을 본다 | 없음 |
| `MediaParserPropertiesTest.documentedEnvironmentNames`(#268-S3) | `BoundedMediaProcessTest.operatingSystemBudgets`(#268-S3)가 속성 바인딩과 기본 일반 경과 시간을 본다 | 문서의 환경 변수 이름으로 음성 예산 12·18을 바인딩하면서 일반 경과 시간 30을 유지하는지 |
| `BoundedMediaProcessTest.abnormalExitBeforeInvalidStderr`(#268-S4) | `MediaUploadScenarioTest.jpegEntropyCorruptionRejected`(#268-S2/S4)가 음성 127·137·152, 같은 stderr, 실행 장애·강제 종료 구분과 모든 진단 필드를 본다 | 없음 |
| `BoundedMediaProcessTest.missingFileIsExecutionFailure`(#268-S4) | `MediaUploadScenarioTest.jpegEntropyCorruptionRejected`(#268-S2/S4)가 일반 경로 254, 같은 stderr, EXECUTION_FAILURE와 예산 경고 대상 제외를 본다 | 없음 |
| `ProcessMediaWorkServiceTest.noBudgetWarningForFormatError`(#268-S7) | `ProcessMediaWorkServiceTest.noBudgetWarningForFormatErrorOrSuccess`(#268-S7)가 시도 3 형식 오류, 거절·무경고·재시도 없음을 본다 | 없음 |
| `ProcessMediaWorkServiceTest.noWarningOnSuccess`(#268-S7) | `ProcessMediaWorkServiceTest.noBudgetWarningForFormatErrorOrSuccess`(#268-S7)가 별도 시도 3 성공, 완료·무경고·재시도 없음을 본다 | 없음 |

### family: 초대 코드·가입·목록·내보내기·나가기 (57 → 30)

가족 초대 코드·가입·목록·내보내기·나가기 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#467). 백엔드 family 패키지의 테스트 메서드를 셌다. #133 번호는 family 폴더만 셌고, 시나리오 번호로 시작하는 테스트는 모든 시나리오가 기본 테스트 2개 이하다. family 폴더의 #133-S1 기본은 2개다. #467 당시에는 pet의 `GetPetOwnerServiceTest`까지 세면 3개였다. (고침 #469: 소유주 조회와 잠금 조회의 모드 단언을 `FamilyAccessScenarioTest.petOwnerPorts`로 옮겼다. `GetPetOwnerServiceTest`를 지워 백엔드 전체의 #133-S1 기본 테스트는 2개다.) 예외 이름은 `[동시성]` 6개, `[경계]` 1개, `[장애]` 1개를 붙였다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `FamilyAccessScenarioTest.lockReturnsOwnerInsideTransaction`(#133) | `FamilyAccessScenarioTest.petOwnerPorts`(#133-S1)가 트랜잭션 안의 잠금 조회 결과와 없는 반려동물의 빈 값을 본다 | 없음 |
| `FamilyInviteScenarioTest.issueNeedsLoginAndPetId`(#133-S2) | `FamilyInviteScenarioTest.issueInviteCode`(#133-S2)가 비로그인 401과 petId 누락 400을 본다 | 없음 |
| `FamilyInviteScenarioTest.joinNeedsCode`(#133-S3) | `FamilyInviteScenarioTest.joinWithCode`(#133-S3)가 공백 코드 400을 본다 | 없음 |
| `FamilyInviteScenarioTest.alreadyInDoesNotConsumeCode`(#133-S4) | `FamilyInviteScenarioTest.unusableCodes`(#133-S4)가 소유주와 가족의 409, 코드 행 유지, 다른 회원의 가입을 본다 | 없음 |
| `FamilyListScenarioTest.ownerOnly`(#133-S6) | `FamilyListScenarioTest.ownerAndFamilySeeList`(#133-S6)가 가족이 없는 반려동물의 소유주와 빈 목록을 본다 | 없음 |
| `FamilyListScenarioTest.familyWithoutMemberRow`(#133-S6) | `FamilyListScenarioTest.ownerAndFamilySeeList`(#133-S6)가 회원 행이 없는 가족의 ID와 닉네임·태그 null을 본다 | 없음 |
| `InviteCodesTest.newCodeUsesSafeAlphabet`(#133-S2) | `FamilyInviteScenarioTest.issueInviteCode`(#133-S2)가 발급 응답 한 건의 코드 형식을 본다 | 코드 1,000개의 형식과 990개를 넘는 고유성. 응답이나 로그 유출을 보지 않아 `[보안]` 이름을 붙이지 않았다 |
| `InviteCodesTest.hashNormalizesInput`(#133-S3) | `FamilyInviteScenarioTest.joinWithCode`(#133-S3)가 공백과 소문자가 섞인 코드로 가입되는 결과를 본다. 프론트엔드 `family-api.test.ts`의 #133-S25는 요청 본문만 본다 | 정규화한 해시가 같은지, 한 글자만 다른 해시가 다른지의 직접 비교. `[보안]` 이름을 붙이지 않았다 |
| `JoinFamilyServiceTest.missingSummaryIsServerError`(#133-S3) | 해당 없음. `ListMyFamilyPetsServiceTest.skipsMissingPet`(#133-S23)은 내 가족 목록에서 요약이 없는 줄을 빼는 다른 서비스다 | 요약 조회 결과가 비었을 때 `IllegalStateException`으로 처리하는 분기. 롤백이나 행 보존을 보지 않아 `[장애]` 이름을 붙이지 않았다 |
| `JoinFamilyServiceTest.petGone`(#133-S4) | `FamilyInviteScenarioTest.unusableCodes`(#133-S4)가 코드 발급 뒤 반려동물을 지우고 그 코드로 가입하면 404이고 멤버십이 생기지 않는지 본다 | 없음 |
| `JoinFamilyServiceTest.revokedWhileWaitingForLock`(#133-S18) | `FamilyLeaveScenarioTest.removeRevokesCodeWhileJoinWaits`(#133-S18)가 같은 404, 가입 요청자의 멤버십 유지, 내보낸 가족의 코드 삭제를 본다 | 없음 |
| `JoinFamilyServiceTest.codeOfOtherPetAfterLock`(#133-S18) | `FamilyInviteScenarioTest.sameValueReissuedToOtherPetWhileWaiting`(#133-S18)가 행을 지운 뒤 새 ID로 넣은 다른 반려동물 재발급의 404, 새 코드 보존, 양쪽 멤버십 미생성을 본다 | 잠금 전후 코드 행 ID는 같고 반려동물 ID만 다른 mock 입력. `pet_id`는 수정할 수 없어 같은 행의 반려동물 변경은 저장되지 않고, ID가 다르면 같은 404로 거절된다 |
| `RemoveFamilyMemberServiceTest.ownerRemovesFamily`(#133-S10) | `FamilyLeaveScenarioTest.ownerRemovesFamily`(#133-S10)가 멤버십과 코드 삭제를 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.nonOwnerCannotRemove`(#133-S10) | `FamilyLeaveScenarioTest.removeRefusals`(#133-S10)가 가족이 비가족을 내보낼 때의 403과 멤버십·코드 행 보존을 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.targetNotFamily`(#133-S10) | `FamilyLeaveScenarioTest.removeRefusals`(#133-S10)가 소유주 요청 404 뒤 비가족 대상의 코드 행이 남는지 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.ownerCannotRemoveSelf`(#133-S10) | `FamilyLeaveScenarioTest.removeRefusals`(#133-S10)가 소유주가 자신을 내보낼 때의 409를 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.removeMissingPet`(#133-S10) | `FamilyLeaveScenarioTest.removeRefusals`(#133-S10)가 없는 반려동물에서 내보내기 404를 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.familyLeaves`(#133-S11) | `FamilyLeaveScenarioTest.familyLeaves`(#133-S11)가 정상 나가기 뒤 멤버십과 코드 행 삭제를 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.ownerCannotLeave`(#133-S11) | `FamilyLeaveScenarioTest.familyLeaves`(#133-S11)가 소유주의 나가기 409를 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.strangerCannotLeave`(#133-S11) | `FamilyLeaveScenarioTest.familyLeaves`(#133-S11)가 비가족 나가기 403 뒤 기존 멤버십과 요청자의 코드 행 보존을 본다 | 없음 |
| `RemoveFamilyMemberServiceTest.leaveMissingPet`(#133-S11) | `FamilyLeaveScenarioTest.familyLeaves`(#133-S11)가 없는 반려동물에서 나가기 404를 본다 | 없음 |
| `PetFamilyMemberTest.join`(#133) | `FamilyAccessScenarioTest.decidesRoleFromPetOwnerAndFamilyTable`(#133-S1)은 가족 역할을, `FamilyListScenarioTest.ownerAndFamilySeeList`(#133-S6)는 목록을 본다 | 저장 전 ID가 null인지, 가입 시각 등 생성 인자가 도메인 필드에 그대로 들어가는지 |
| `PetFamilyMemberTest.requiresPetAndMember`(#133) | 해당 없음 | 반려동물이나 회원 ID가 null이면 `IllegalArgumentException`이 나는 두 입력 |
| `PetFamilyMemberTest.onlyOwnerAndFamilyCanRecord`(#133) | `FamilyRecordingAccessScenarioTest.diaryAccess`(#32-S30/S31)는 가족의 일기 작성을, `missingAndStrangers`(#32-S31/#31-S31/#33-S20)는 비가족의 기록 접근 거절을 본다 | 세 역할의 `canRecord()` 반환값 직접 비교 |
| `PetInviteCodeTest.issueSetsExpiryAfter24Hours`(#133-S2) | `FamilyInviteScenarioTest.issueInviteCode`(#133-S2)가 발급 응답의 24시간 만료와 DB에 남은 발급자를 본다 | 저장 전 ID가 null인지, 발급 시각 등 발급 인자가 도메인 필드에 그대로 들어가는지 |
| `PetInviteCodeTest.issueRequiresValues`(#133) | 해당 없음 | 반려동물 ID, 해시, 발급자 ID가 각각 null이거나 해시가 공백일 때 `IllegalArgumentException`이 나는 네 입력 |
| `PetInviteCodeTest.restoreKeepsStoredValues`(#133) | 해당 없음 | 복원된 ID·만료 시각·생성 시각을 입력과 직접 비교하는 검사 |

같은 번호끼리 합친 테스트는 다음과 같다.

- #133-S1의 트랜잭션 안 잠금 조회와 없는 반려동물의 빈 값은 `FamilyAccessScenarioTest.petOwnerPorts`에 모았다.
- #133-S2의 비로그인 401과 petId 누락 400은 `FamilyInviteScenarioTest.issueInviteCode`에 모았다. 코드 한 건의 형식과 24시간 만료도 여기서 본다.
- #133-S3의 공백 코드 400은 `FamilyInviteScenarioTest.joinWithCode`에 모았다. 공백과 소문자가 섞인 코드의 가입도 여기서 본다.
- #133-S4의 소유주·가족 409, 코드 행 유지, 다른 회원 가입은 `FamilyInviteScenarioTest.unusableCodes`에 모았다.
- #133-S6의 가족 없는 빈 목록과 회원 행 없는 가족의 ID·닉네임·태그 null은 `FamilyListScenarioTest.ownerAndFamilySeeList`에 모았다.
- #133-S10의 비가족 대상 403과 코드 보존, 소유주의 비가족 404, 자신 내보내기 409, 없는 반려동물 404는 `FamilyLeaveScenarioTest.removeRefusals`에 모았다. 정상 내보내기의 멤버십·코드 삭제는 `FamilyLeaveScenarioTest.ownerRemovesFamily`가 본다.
- #133-S11의 정상 나가기, 소유주 409, 비가족 403과 코드 보존, 없는 반려동물 404는 `FamilyLeaveScenarioTest.familyLeaves`에 모았다.
- #133-S18의 잠금 중 코드 폐기는 `FamilyLeaveScenarioTest.removeRevokesCodeWhileJoinWaits`가, 다른 반려동물 재발급은 `FamilyInviteScenarioTest.sameValueReissuedToOtherPetWhileWaiting`가 본다.

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[동시성]` `FamilyInviteScenarioTest`의 `codeExpiresWhileWaitingForLock`(#133-S4)·`sameValueReissuedToOtherPetWhileWaiting`(#133-S18), `FamilyLeaveScenarioTest`의 `issueFirstThenRemove`·`removeFirstThenIssue`·`removeRevokesCodeWhileJoinWaits`(#133-S18), `JoinFamilyServiceTest.sameHashDifferentRowAfterLock`(#133-S18)을 남겼다. (고침 #1079: `issueFirstThenRemove`·`removeFirstThenIssue`는 지웠다. [초대 코드는 소유주만 발급](#초대-코드는-소유주만-발급-1079) 참고)
- `[경계]` `PetInviteCodeTest.usableOnlyBeforeExpiry`(#133-S4)를 남겼다.
- `[장애]` `FamilyLeaveScenarioTest.failedCodeDeletionRollsBackMembership`(#133-S10)를 남겼다.

번호 없이 남긴 테스트는 다음과 같다. 저장소 제약, 잠금 대기 뒤의 소유주 조회, 발급 때 만료 코드 정리, 해시 알고리즘과 키 동작을 직접 확인한다. 이 단언을 다루는 #133 시나리오 번호가 없다.

- `FamilyAccessScenarioTest.sameMemberCannotJoinTwice`는 같은 회원이 같은 반려동물에 두 번 저장될 때의 유니크 제약을 본다.
- `FamilyAccessScenarioTest.lockWaitsForHolderAndReadsCommittedOwner`는 잠금 대기 뒤 커밋된 소유주 조회를 본다.
- `FamilyInviteScenarioTest.issueDeletesExpiredCodesOfSamePet`는 새 코드를 발급하면 같은 반려동물의 만료 코드만 지우고, 거절된 발급은 정리하지 않는지 본다. (고침 #1079: 예전 코드를 모두 지우는 `issueReplacesCodesOfSamePet`(#1079-S1)으로 바꿨다)
- `InviteCodesTest`의 `hashIsHmacWithDerivedKey`·`hashDependsOnServerKey`·`blankSecretUsesTemporaryKey`는 HMAC-SHA256, 서버 키에 따른 해시, 빈 비밀값의 임시 키를 본다.

### report: 신고 접수·관리자 목록 (56 → 25)

신고 접수와 관리자 목록 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#468). 백엔드 report 패키지의 테스트 메서드를 셌다. 시나리오마다 기본 테스트는 2개 이하다. 예외 이름은 `[권한]` 2개, `[동시성]` 3개, `[이관]` 1개를 붙였다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `AdminReportControllerTest.returnsListWithWireFormat`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 HTTP 200, 문자열 커서, 목록 항목의 키 9개, DB에 저장한 시각을 UTC ISO-8601로 쓴 값을 본다 | `Instant.EPOCH`의 고정 문자열과 `DELETED`의 관리자 HTTP 응답 값 |
| `AdminReportControllerTest.ignoresListConditionsInHeaders`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 `Status: RESOLVED`, `Size: 5`, `Cursor: 11` 헤더만 보냈을 때 PENDING 신고 ID 51~32의 20건과 다음 커서 `"32"`를 본다 | 없음 |
| `AdminReportControllerTest.bindsExplicitListConditions`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 쿼리와 헤더의 상태·크기·커서가 충돌할 때 URL 값에 맞는 신고와 다음 커서를 본다 | 없음 |
| `ReportListItemResponseTest.onlyAgreedSummaryFieldsAreExposed`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 응답 최상위 키 두 개와 첫 페이지 모든 항목의 키 9개를 본다. 첫 항목의 값과 만료 전후의 스냅샷 제목도 본다. `ReportListScenarioTest.deletedPostReportStaysInList`(#112-S11)는 목록 유스케이스에서 `DELETED`와 신고 당시 제목을 본다 | `DELETED`의 관리자 HTTP 응답 값과 단위 테스트의 고정 시각 문자열 |
| `ReportListItemResponseTest.emptyPageIncludesNullCursor`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 빈 `items` 배열과 명시적인 `nextCursor: null`을 본다 | 없음 |
| `ListReportsRequestTest.defaultsToFirstPendingPage`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 쿼리를 생략했을 때 PENDING 첫 페이지 20건을 본다 | 변환된 쿼리 객체의 상태·크기·null 커서를 직접 비교하는 검사 |
| `ListReportsRequestTest.acceptsSupportedPageBoundaries`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 `size=1`의 PENDING 1건과 다음 커서를 본다. PENDING 51건에서 `size=50`과 Long 최댓값 커서를 보내면 정확히 50건과 50번째 신고 ID인 다음 커서 `"2"`를 받는지 본다 | Long 최댓값 커서를 쿼리 객체의 커서와 직접 비교하는 검사 |
| `ListReportsServiceTest.derivesCursorFromLastReturnedReport`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 첫 두 페이지에서는 각각 마지막 신고 ID를 다음 커서로 받는지 본다. 받은 커서로 조회하면 마지막 페이지에서 ID 11~1과 null 커서를 받는다. `ReportListScenarioTest.deletedPostReportStaysInList`(#112-S11)는 `VISIBLE`과 `DELETED`를 본다 | 가짜 저장소 항목에 `VISIBLE`을 붙인 목록 결과 객체 전체를 직접 비교하는 검사 |
| `ListReportsServiceTest.endsOnEmptyResult`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 `status=DISMISSED&size=50&cursor=15`에서 빈 목록과 null 커서를 본다 | 없음 |
| `ListReportsServiceTest.rejectsUnknownStoredCode`(#92-S1) | `AdminReportListScenarioTest.readsReportPagesThroughAdminRoute`(#92-S1)가 정상 조회 뒤 `reason_type`이 `UNKNOWN`인 행을 넣고 다시 요청하면 `IllegalArgumentException`이 전파되는지 본다 | 없음 |
| `ListReportsRequestTest.rejectsInvalidSize`(#92-S5) | `ListReportsRequestTest.rejectsInvalidListConditions`(#92-S5)가 빈 값, 0, -1, 51, 소수 표기, 문자, Long 범위 초과의 예외와 안내 문구를 본다 | 없음 |
| `ListReportsRequestTest.rejectsInvalidCursor`(#92-S5) | `ListReportsRequestTest.rejectsInvalidListConditions`(#92-S5)가 빈 값, 0, -1, 앞 공백, 더하기 부호, 지수 표기, Long 범위 초과의 예외와 안내 문구를 본다 | 없음 |
| `AdminReportControllerTest.rejectsDuplicateEncodedQueryKey`(#92-S5) | `AdminReportControllerTest.mapsBadInputToValidationError`(#92-S5)가 `size=5&%73ize=6`에서 400 `VALIDATION`과 size 안내 문구를 본다 | 없음 |
| `ReportTest.capturesSnapshot`(#112-S1) | `ReportScenarioTest.reportPost`(#112-S1)가 HTTP 201과 저장 행의 대상·작성자·신고자·SPAM·null 설명을 본다. 스냅샷의 제목·본문·카테고리·버전도 본다 | 저장 전 도메인 객체의 필드 값을 직접 비교하는 검사 |
| `ReportTest.postTargetNeedsSnapshot`(#112-S1) | `PostReportTargetAdapterTest.treatsMissingPostValueAsBrokenData`(#112-S16)가 제목·본문·카테고리 각각이 null일 때 깨진 데이터 예외를 본다. 원인은 `InvalidReportException`으로 확인한다 | 도메인 생성자를 직접 호출해 null 제목·본문·카테고리를 각각 거절하는 검사 |
| `PostReportTargetAdapterTest.mapsCompletePost`(#112-S1) | `ReportScenarioTest.reportPost`(#112-S1)가 저장 행의 작성자와 스냅샷의 버전·제목·본문·카테고리를 본다 | 어댑터가 만든 `ReportTarget`의 매핑 값을 직접 비교하는 검사 |
| `PreviousReportTest.rejectsMissingVersion`(#112-S4) | `PreviousReportTest.allowsOnlyDismissedWithNewerVersion`(#112-S4)가 이전 신고의 버전이 null일 때 `IllegalStateException`을 본다. 비교할 글 버전이 null일 때는 `IllegalArgumentException`을 본다 | 없음 |
| `ReportTest.rejectsOwnTarget`(#112-S6) | `ReportScenarioTest.ownPost`(#112-S6)가 작성자 본인의 신고에서 403 `FORBIDDEN`, 기존 안내 문구, 신고 행이 생기지 않음을 본다 | `OwnTargetReportException`과 상위 예외 타입을 직접 확인하는 검사 |
| `ReportTest.otherStripsDetail`(#112-S8) | `ReportScenarioTest.otherWithDetail`(#112-S8)가 같은 OTHER 입력으로 앞뒤 공백을 지운 설명이 저장되는지 본다 | 없음 |
| `ReportTest.rejectsUnknownReason`(#112-S9) | `ReportScenarioTest.validatesReportReason`(#112-S9)가 유형 생략·`spam`·`UNKNOWN`·JSON 숫자 1의 400 `VALIDATION`과 신고 행이 생기지 않음을 본다 | 유형이 빈 문자열 또는 문자열 `"1"`인 입력과 도메인 예외 타입을 직접 확인하는 검사 |
| `ReportTest.rejectsBlankOtherDetail`(#112-S9) | `TextTrimTest.trimsWhitespaceAndRejectsBlankOtherDetail`(#112-S9)가 null·빈 문자열·공백·줄바꿈과 탭·BOM·전각 공백의 거절을 본다. `ReportScenarioTest.validatesReportReason`(#112-S9)는 OTHER 설명 생략과 BOM에 공백을 붙인 설명의 400을 본다 | 없음 |
| `ReportTest.otherDetailLength`(#112-S9) | `ReportScenarioTest.validatesReportReason`(#112-S9)가 1자와 앞뒤에 공백을 붙인 200자의 201 및 저장값을 본다. 201자는 400 `VALIDATION`이고 신고 행이 생기지 않는지 본다 | 없음 |
| `ReportTest.rejectsNulInDetail`(#112-S9) | `ReportScenarioTest.validatesReportReason`(#112-S9)가 같은 NUL 입력의 400 `VALIDATION`과 신고 행이 생기지 않음을 본다 | 도메인 예외 타입과 `설명에 쓸 수 없는 문자가 있어요.` 문구를 직접 확인하는 검사 |
| `ReportTest.rejectsUnpairedSurrogateInDetail`(#112-S9) | `ReportScenarioTest.validatesReportReason`(#112-S9)가 설명 중간의 단독 상위·하위 서로게이트, 하위와 상위가 역순인 쌍, 설명 끝의 단독 상위 서로게이트에 대해 400과 신고 행이 생기지 않음을 본다. 짝을 이룬 이모지는 201이고 설명이 그대로 저장되는지 본다 | 도메인 예외 문구 |
| `ReportTest.rejectsDetailOnNonOther`(#112-S9) | `ReportScenarioTest.validatesReportReason`(#112-S9)가 SPAM 설명의 앞뒤 공백을 지워 저장하고 공백뿐인 설명은 null로 저장하는지, 공백을 지운 201자와 NUL이 든 설명은 400 `VALIDATION`이고 신고 행이 생기지 않는지 본다 (고침 #600: OTHER가 아닌 유형도 설명을 받게 되어 거절 확인을 저장 확인으로 바꿈) | SPAM 외의 OTHER가 아닌 유형에 같은 설명을 넣는 조합 |
| `TextTrimTest.keepsWhatJavaScriptTrimKeeps`(#112-S9) | `TextTrimTest.trimsWhitespaceAndRejectsBlankOtherDetail`(#112-S9)가 U+001C~U+001F를 글 앞뒤에 붙였을 때 그대로 남는지 본다 | 없음 |
| `ReportTest.targetTypeOnlyPost`(#112-S14) | `ReportScenarioTest.invalidTarget`(#112-S14)이 대상 종류 생략·`post`·`COMMENT`·`UNKNOWN`의 400 `VALIDATION`과 안내 문구를 본다. `ReportScenarioTest.reportPost`(#112-S1)는 `POST`로 신고가 접수되는지 본다 | 대상 종류가 빈 문자열인 입력과 도메인 변환 결과를 직접 확인하는 검사 |
| `ReportTest.targetIdPositive`(#112-S14) | `ReportScenarioTest.invalidTarget`(#112-S14)이 ID 생략·0·-1·문자열의 400 `VALIDATION`과 신고 행이 생기지 않음을 본다 | 도메인 생성자에 null·0·-1을 직접 넘길 때의 예외 타입 |
| `PostReportTargetAdapterTest.treatsEmptyPostTextAsBrokenData`(#112-S16) | `PostReportTargetAdapterTest.treatsMissingPostValueAsBrokenData`(#112-S16)가 제목·본문·카테고리 각각이 빈 문자열일 때 `StoredDataInvalidException`을 본다. 원인은 `InvalidReportException`으로 확인한다 | 없음 |
| `ReportTest.postTargetRejectsEmptyText`(#112-S16) | `PostReportTargetAdapterTest.treatsMissingPostValueAsBrokenData`(#112-S16)가 빈 제목, 공백과 줄바꿈뿐인 본문, 전각 공백뿐인 카테고리의 깨진 데이터 예외를 본다. 원인은 `InvalidReportException`으로 확인한다 | 없음 |
| `ReportTest.rejectsMissingTarget`(번호 없음) | `PostReportTargetAdapterTest.treatsMissingPostValueAsBrokenData`(#112-S16)가 글의 작성자나 버전이 null일 때 깨진 데이터 예외를 본다. 원인은 `InvalidReportException`으로 확인한다 | `Report.receive`에 신고 대상 또는 신고자를 각각 null로 넘기면 `InvalidReportException`이 나는 검사 |

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[권한]` `AdminReportControllerTest.rejectsRequestsOutsideAdminRole`과 `AdminReportControllerTest.rejectsInvalidAccessToken`(#92-S4)을 남겼다.
- `[동시성]` `ReportConcurrentCreateTest.concurrentDuplicateReport`(#112-S5), `ReportConcurrentCreateTest.editCommittedAfterRead`와 `ReportConcurrentCreateTest.deleteCommittedAfterRead`(#112-S13)를 남겼다.
- `[이관]` `ReportScenarioTest.reapplySchema`(#112-S3)를 남겼다.

### pet: 프로필·출생 정보·사진·소유주 이전 (87 → 70)

프로필·출생 정보·사진·소유주 이전 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#469). 백엔드 pet 패키지의 테스트 메서드를 셌다. pet 테스트가 다루는 각 시나리오의 기본 테스트는 백엔드 전체에서 2개 이하다. 예외 이름은 `[동시성]` 1개, `[장애]` 2개, `[이관]` 2개를 붙였다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `GetPetOwnerServiceTest.returnsModeFromSamePet`(#133-S1) | `FamilyAccessScenarioTest.petOwnerPorts`(#133-S1)가 일반 조회와 트랜잭션 안의 잠금 조회에서 소유주와 `ACTIVE`·`GARDEN`을 본다. 없는 반려동물의 빈 값도 본다. | 없음 |
| `PetOwnerTransferScenarioTest.rejectsStaleOwner`(#133-S13) | `PetOwnerTransferScenarioTest.changesOwnerAndKeepsAvailableTag`(#133-S13)가 기대 소유주가 다를 때의 `PetConcurrentModificationException`과 `old1`의 소유주·태그 보존을 본다. 그 뒤 정상 이전 시 태그 `keep`, 이름, 출생 연도가 유지되는지 본다. | 없음 |
| `PetBirthYearScenarioTest.legacyBirthdayRoundTrips`(#178-S3) | `PetBirthYearScenarioTest.oldDateAndUnknownAreCompatible`(#178-S3)가 날짜 없이 1899년과 새 이름을 보내면 이름이 바뀌고 기존 날짜가 유지되는지 본다. 날짜 `1899-12-31`과 연도를 함께 보내면 성공하는지 본다. 1898년으로 수정하면 400 `VALIDATION`이고 날짜 `1899-12-31`이 유지되는지 본다. | 없음 |
| `PetBirthYearTest.exactDate`(#178-S3) | `PetBirthYearScenarioTest.oldDateAndUnknownAreCompatible`(#178-S3)가 `2020-05-12`와 2020을 함께 등록한 응답의 날짜·연도를 본다. 저장 행의 `birth_year`가 `NULL`인지 본다. `1899-12-31`의 응답 연도도 본다. | 없음 |
| `PetBirthYearSchemaUpgradeTest.databaseRejectsBothRepresentations`(#178-S3) | `PetBirthYearSchemaUpgradeTest.migrationPreservesRowsAndCanRepeat`(#178-S3)가 첫 이관 직후 날짜와 연도를 함께 저장하는 INSERT·UPDATE의 거절과 행 전체 보존을 본다. 그 뒤 저장한 유효 연도 2021이 재이관 후에도 남는지 본다. | 없음 |
| `PetBirthYearTest.invalidEditIsAtomicInDomain`(#178-S5) | `PetBirthYearScenarioTest.badInputCannotCreateOrMutate`(#178-S5)가 잘못된 출생 정보의 등록과 수정을 모두 400 `VALIDATION`으로 거절하는지 본다. 기존 행의 종이 `DOG`인지 확인하고, 수정마다 `species: CAT`을 함께 보낸 뒤 행 전체와 행 수가 그대로인지 본다. | 연도만 저장된 도메인 객체를 직접 수정하는 입력과 `InvalidPetProfileException` 타입, 수정 거절 뒤 객체의 상태 보존을 검사하지 않는다. HTTP 테스트는 DB 행을 확인하므로 도메인 객체의 일부 필드가 바뀌어도 DB에 반영되지 않으면 통과한다. |
| `PetExceptionPropagationTest.storageFailureIsNotValidation`(#72-S1) | `PetExceptionPropagationTest.preservesEditAndCreateFailures`(#72-S1)이 등록 저장 포트가 던진 장애를 같은 예외 인스턴스로 전파하는지 본다. | 없음 |
| `PetExceptionPropagationTest.createRejectsInvalidProfile`(#72-S1) | `PetScenarioTest.domainValidationUsesCommonHandler`(#72-S1)가 이름이 공백인 등록의 400 `VALIDATION`과 이름 안내 문구를 본다. 거절 뒤 목록이 비어 있는지 본다. | 등록 서비스를 직접 호출했을 때의 `InvalidPetProfileException`·`RuleViolationException` 타입과 저장 포트 미호출을 검사하지 않는다. |
| `PetExceptionPropagationTest.modePreservesException`(#72-S1) | `PetScenarioTest.domainValidationUsesCommonHandler`(#72-S1)가 모드 `null`·공백·`UNKNOWN`의 400 `VALIDATION`과 안내 문구를 본다. 거절 뒤 이름과 모드가 그대로인지 본다. | `ACTIVE`로 모드를 바꾸는 도메인 호출에 주입한 예외의 동일성과 저장 포트 미호출을 검사하지 않는다. |
| `PetExceptionPropagationTest.parserErrorsRemainValidation`(#72-S1) | `PetScenarioTest.domainValidationUsesCommonHandler`(#72-S1)가 등록 종류와 변경 모드에 각각 `null`·공백·`UNKNOWN`을 보냈을 때의 400 `VALIDATION`과 안내 문구를 본다. | 파서 직접 호출의 `InvalidPetException`·`RuleViolationException` 타입을 검사하지 않는다. |
| `PetSpeciesCatalogTest.frontendUsesSameCodesAsServer`(#85-S18) | `AccessiblePetScenarioTest.readsLegacyStandardAndCustomSpecies`(#85-S18)가 프론트 종류 목록이 있는 저장소 루트를 찾고, 목록의 코드 집합이 서버의 `PetSpecies` 열거형과 일치하는지 본다. | Docker 없이 도는 단위 실행이 빠진다. 코드 대조는 Docker가 필요한 시나리오에서 본다. |
| `PetBirthYearTest.yearOnly`(#178-S1) | `PetBirthYearScenarioTest.yearOnlyPersistsAcrossAllResponses`(#178-S1)가 연도만 등록했을 때 날짜 없음과 저장 연도·나이를 본다. `PetBirthYearScenarioTest.seoulYearBoundaryDoesNotWrite`(#178-S2)가 다음 해의 나이를 본다. | 도메인 객체에 기준일을 직접 넘겨 나이를 계산하는 검사가 빠진다. |
| `PetBirthYearTest.transitions`(#178-S4) | `PetBirthYearScenarioTest.editsPreserveOrSwitchDate`(#178-S4)가 같은 연도의 날짜 보존, 다른 연도로의 전환, 날짜와 연도를 함께 보냈을 때의 날짜 복원과 `birth_year` 초기화를 본다. | 도메인에 날짜만 넘겨 날짜를 복원하는 호출을 검사하지 않는다. |
| `PetTest.ownershipBelongsToDomain`(#46-S9) | `PetScenarioTest.accessOtherMembersPet`(#46-S9)이 다른 회원의 조회·수정·모드 변경·삭제 거절과 기존 이름·모드 보존을 본다. | 도메인에 소유주·다른 회원·`null`을 직접 넘기는 검사가 빠진다. |
| `PetTest.invalidModeKeepsState`(#46-S7) | `PetScenarioTest.changePetModeWithInvalidValue`(#46-S7)가 `PARK`의 400 `VALIDATION`과 안내 문구를 본다. 기존 모드 `ACTIVE`가 유지되는지 본다. | 도메인에 모드 `null`을 직접 넘겼을 때의 예외 타입과 상태 보존을 검사하지 않는다. |
| `PetTest.customSpeciesRequiresNameOnWrites`(#85-S14) | `PetScenarioTest.rejectsInvalidSpeciesWrites`(#85-S14)가 `customSpeciesName`이 공백이거나 생략된 `CUSTOM` 등록의 400 `VALIDATION`을 본다. 이름을 `다른 이름`으로 바꾸면서 `customSpeciesName` 없이 `CUSTOM`을 보내는 수정도 400 `VALIDATION`인지 본다. 마지막 조회에서 이름 `콩이`와 종 `CAT`이 유지되는지 본다. | 도메인 생성·수정에 직접 입력 이름 `null`을 넘겼을 때의 예외 타입과 수정 거절 뒤 객체의 상태 보존을 검사하지 않는다. HTTP 테스트는 DB 행을 확인하므로 도메인 객체의 일부 필드가 바뀌어도 DB에 반영되지 않으면 통과한다. |
| `PetConcurrentUpdateTest.staleVersionSaveIsRejected`(#46, 시나리오 번호 없음) | `PetConcurrentUpdateTest.editDoesNotClobberCommittedModeChange`(#46, 시나리오 번호 없음)가 모드 변경이 먼저 커밋됐을 때 오래된 버전의 저장 거절과 모드·이름 보존을 본다. `PetConcurrentUpdateTest.staleHttpEditReturnsConflict`(#72-S5)가 같은 충돌의 HTTP 409와 모드·이름 보존을 본다. | 대기 없이 오래된 도메인 객체를 직접 저장하는 별도 통합 검사가 빠진다. |

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[동시성]` `PetProfilePhotoScenarioTest.concurrentReplacement`(#130-S7)를 남겼다.
- `[장애]` `PetProfilePhotoScenarioTest.replacementRollsBackAfterUpdatingReferences`와 `PetProfilePhotoScenarioTest.petDeletionRollsBackAfterReleasingPhoto`(#130-S7)를 남겼다.
- `[이관]` `PetBirthYearSchemaUpgradeTest.migrationPreservesRowsAndCanRepeat`와 `PetBirthYearSchemaUpgradeTest.constraintValidatesExistingRows`(#178-S3)를 남겼다.

### postcard: 요청·생성·보관·정리 (#470 당시 52 → 48)

엽서 요청·생성·보관·정리 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#470). 당시 백엔드 postcard 패키지의 테스트 메서드가 52개에서 48개로 줄었고, 각 시나리오의 기본 테스트는 백엔드 전체에서 2개 이하였다. 예외 이름은 `[동시성]` 3개, `[이관]` 1개, `[외부]` 1개, `[경계]` 2개를 붙였다. Gemini 전환 뒤의 확인 위치와 빠진 검사를 아래에 반영했다(#797).

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `PostcardSchemaUpgradeTest.reRunKeepsGenerators`(#103-S4) | `PostcardSchemaUpgradeTest.existingRowsGetFakeGenerator`(#103-S4)가 한 행의 생성기를 `cloudflare`로 바꾼 뒤 스키마 업데이트를 다시 실행할 수 있는지 본다. 두 행의 생성기 값이 각각 `cloudflare`와 `fake`로 남고, 확인 대상 열이 2개인지 본다. | 없음 |
| `CloudflarePostcardImageAdapterTest.missingOrUnknownImageFails`, `CloudflarePostcardImageAdapterTest.brokenImageFails`, `CloudflarePostcardImageAdapterTest.errorResponseBecomesFailureWithoutSecrets`(#103-S7) | `GeminiPostcardImageAdapterTest.invalidResponsesFailWithoutSecrets`(#797-S3)가 그림이 없는 응답, 알 수 없는 바이트, 잘린 JPEG를 각각 `PostcardGenerationFailedException`으로 처리하는지 본다. HTTP 오류를 포함한 실패 응답에서 예외와 로그에 키와 외부 응답 본문이 남지 않는지도 본다. | 잘리거나 중간이 깨진 PNG 응답과 Cloudflare 오류 번호를 확인하던 검사가 빠진다. |
| `CloudflarePostcardImageAdapterTest.generatorSettingPicksCloudflare`, `CloudflarePostcardImageAdapterTest.missingCredentialsFailAtStartup`(#103-S7) | `GeminiPostcardScenarioTest.selectsAndStoresGemini`(#797-S2)가 Gemini 생성기만 등록되고 엽서 행에 `gemini`가 저장되는지 본다. `GeminiPostcardImageAdapterTest.missingApiKeyFailsAtStartup`(#797-S2)가 키를 비워 두면 시작에 실패하는지 본다. | Cloudflare 계정 ID와 토큰을 보내고 누락을 거절하는 검사가 빠진다. |
| `CloudflarePostcardImageAdapterTest.sendsPhotoAndReturnsPng`(#103-S7) | `PostcardWorkScenarioTest.noteAndSpeciesAtRequest`(#512-S1)가 생성기에 추가 설명과 요청 당시의 종이 전달되는지 본다. `GeminiPostcardImageAdapterTest.sendsInputsAndReturnsImage`(#797-S1)가 Gemini 요청에 글·추가 설명·사진이 실리고, 응답의 JPEG와 PNG를 실제 형식으로 돌려주는지 본다. | Cloudflare 응답에서 PNG를 꺼내 돌려주는 검사가 빠진다. |
| `CloudflarePostcardImageAdapterTest.photoIsShrunkBelow512`(#103-S7) | `GeminiPostcardImageAdapterTest.sendsInputsAndReturnsImage`(#797-S1)가 참고 사진의 JPEG 바이트를 그대로 보내는지 본다. | 참고 사진의 긴 변을 511px로 축소하는 검사가 빠진다. |

예외 이름을 붙여 남긴 검사와 Gemini로 옮긴 프롬프트 검사는 다음과 같다.

- `[동시성]` `PostcardScenarioTest.concurrentMemberLimit`(#103-S3), `PostcardScenarioTest.concurrentTotalLimit`(#103-S3), `PostcardWorkSchedulerTest.slowGenerationDoesNotHoldSchedulerThread`(#103-S4)를 남겼다.
- `[이관]` `PostcardSchemaUpgradeTest.existingRowsGetFakeGenerator`(#103-S4)를 남겼다.
- `[외부]` `GeminiPostcardImageAdapterTest.invalidResponsesFailWithoutSecrets`(#797-S3)가 실패 응답을 확인한다.
- `[경계]` `GeminiPostcardImageAdapterTest.longContentIsClippedSafely`(#103-S7)가 긴 일기 글을 자를 때 두 칸 문자를 반으로 나누지 않는지 본다.
- `GeminiPostcardImageAdapterTest.questionAnswerPromptSeparatesQuestionAndClippedAnswer`(#125-S4)가 질문 전체의 큰따옴표를 작은따옴표로 바꾸고 답변의 앞 1,000자를 따로 담는지 본다. 일기용 문구가 들어가지 않는지도 본다.
- `GeminiPostcardImageAdapterTest.withoutPhotoUsesSpecies`(#512-S2)가 사진이 없으면 품종 없이 종만 프롬프트에 쓰는지 본다.
- `GeminiPostcardImageAdapterTest.nonDogOrCatUsesGenericAnimal`(#85-S18)이 새 동물 종류와 기존 `OTHER`에 공통 영어 표현을 쓰는지 본다.
- [PostcardScenarioTest.requiresCurrentConsent](../backend/src/test/java/com/pawmento/postcard/PostcardScenarioTest.java#L349)(#892-S3)가 동의·연령 확인·버전이 맞지 않는 요청을 거절하고 엽서·사용량·복사 사진·외부 요청이 늘지 않는지 본다. (고침 #892: 기존 #797-S9 테스트에 두 동의와 버전 항목을 더하고 테스트 번호를 #892-S3으로 바꿨다.)
- [postcard-api.test.ts](../frontend/tests/postcard-api.test.ts#L125)의 `#892-S1 두 동의 고지를 제공하고 세 확인이 모두 있어야 엽서를 요청한다`가 고지 항목과 전송 조건, 요청 본문을 본다. (고침 #892: 기존 #129-S4의 요청 테스트를 #892-S1로 바꿨다. 상세 조회 테스트는 #129-S4를 유지한다.)

### community: 글·수정·삭제·동시 수정 (42 → 35)

글 생성·수정·삭제·동시 수정 테스트를 [시나리오당 테스트 수](testing.md#시나리오당-테스트-수)와 [테스트를 합칠 때](testing.md#테스트를-합칠-때) 기준으로 다시 봤다(#471). 백엔드 community 패키지의 테스트 메서드는 42개에서 35개로 줄었다. community 테스트가 다루는 각 시나리오의 기본 테스트는 백엔드 전체에서 2개 이하다. 예외 이름은 `[동시성]` 2개를 붙였다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `PostTest.createRejectsInvalidText`(#21-S2) | `PostTest.validatesCreateInputs`(#21-S2)가 제목 100자와 본문 5000자를 함께 받아들이고, 제목 101자와 본문 5001자를 각각 거절하는지 본다. 공백·`null` 제목과 공백 본문에 `InvalidPostException`이 나고, 공백 제목의 예외가 `RuleViolationException`에도 해당하는지 본다. | 없음 |
| `PostTest.nonBreakingSpaceIsBlank`(#21-S2) | `PostTest.validatesCreateInputs`(#21-S2)가 NBSP만 있는 제목과 BOM·U+202F만 있는 본문을 거절하는지 본다. 제목 양끝의 NBSP와 U+3000을 지우는지도 본다. | 없음 |
| `PostTest.separatorControlCharsAreNotSpace`(#21-S2) | `PostTest.validatesCreateInputs`(#21-S2)가 제목 양끝의 U+001C·U+001F와 본문의 U+001D를 보존하는지 본다. | 없음 |
| `PostTest.createRequiresAuthorAndCategory`(#21-S2) | `PostTest.validatesCreateInputs`(#21-S2)가 작성자와 카테고리에 각각 `null`을 넘겼을 때 `InvalidPostException`으로 거절하는지 본다. | 없음 |
| `TextLengthTest.bomIsSpaceButSeparatorsAreNot`(#21-S2) | `PostScenarioTest.createPostWithInvalidTitle`(#21-S2)이 요청 DTO의 같은 `TextLength` 검증을 거쳐 BOM 한 글자와 NBSP 두 글자로 된 제목은 400, U+001C와 U+001F 한 글자로 된 제목은 각각 201을 받는지 본다. | NBSP 한 글자를 요청 검증기에 직접 넣어 거절을 단언하는 검사가 빠진다. `PostTest.validatesCreateInputs`는 이 입력에서 요청 검증과 도메인의 판단이 일치하는지 본다. |
| `TextLengthTest.sameRuleAsDomain`(#21-S2) | `PostTest.validatesCreateInputs`(#21-S2)가 U+0000~U+FFFF 각각을 한 글자 제목으로 넣고 요청 검증과 도메인이 같은 결과를 내는지 본다. | 없음 |
| `PostTest.authorEdits`(#21-S8) | `PostTest.editsOnlyWithValidText`(#21-S8)가 공백 본문 수정을 거절한 뒤 같은 글을 유효한 값으로 수정하고, 제목 양끝의 공백이 사라지며 카테고리·제목·본문이 바뀌는지 본다. | 없음 |
| `PostTest.invalidEditKeepsState`(#21-S8) | `PostTest.editsOnlyWithValidText`(#21-S8)가 본문을 공백 한 칸으로 고치면 `InvalidPostException`이 나고 원래 카테고리·제목·본문이 그대로인지 본다. | 없음 |
| `PostTest.authorDeletes`(#21-S9) | `PostScenarioTest.deletePost`(#21-S9)가 같은 `Post.delete`를 거쳐 삭제할 때 204를 받고, 상세는 404이고 목록에서 빠지며 DB 행에 `deleted_at`이 채워지는지 본다. 다시 지우면 404인지도 본다. | DB 없이 도메인 객체의 `isDeleted()` 플래그가 `true`가 되는지 직접 확인하는 검사가 빠진다. |

예외 이름을 붙여 남긴 테스트는 다음과 같다.

- `[동시성]` `PostConcurrentUpdateTest.editAfterDeleteIsRejected`(#21-S14)와 `PostConcurrentUpdateTest.laterEditIsRejected`(#21-S14)를 남겼다.

## 비밀번호 바꾸기 서비스 테스트 정리 (#280)

#280 PR 3 리뷰로 `ResetPasswordServiceTest`(mock 7개)를 지우고, 같은 시나리오를 `PasswordResetScenarioTest`(HTTP+DB)에서 확인한다. 내부 포트의 호출 순서·호출 생략만 보던 단언은 옮기지 않는다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #280-S10·S11: 용도별 토큰 사용, 새 해시 저장, "변경"·"설정" 알림 | `resetPassword`, `setPasswordForSocialOnlyMember`. 바꾼 뒤 보낸 기록이 남는지는 `resetKeepsSendHistory` | 없음 |
| #280-S12: 빈 토큰은 해시·DB 전에 400 | 빈 토큰 검사를 `ResetPasswordRequest`의 `@NotBlank`로 옮기고 `tokenMustMatch`가 빈 토큰 400을 확인 | 없음 |
| #280-S12: 틀린 토큰은 비밀번호·알림을 바꾸지 않음 | `tokenMustMatch`, `strangerIsSameError` (알림 메일 없음 단언 유지) | 없음 |
| #280-S15: 알림 실패에도 변경 유지 | `mailFailureKeepsChange` (204, 새 비밀번호 로그인, 경고 로그). 메일 제목·본문·링크 없음은 `SmtpVerificationMailAdapterTest.sendsPasswordChangedMail` | 없음 |
| #280-R8: 알림을 뒤에서 하는 일에 맡김 | 알림을 응답 전에 바로 보내도록 바꿔 테스트를 지우고, 대기열이 가득 차도 알림이 가는지를 `changedMailIsNotDroppedWhenBackgroundIsFull`로 확인 | 없음 |

## 내 주변 목록을 이 지역 장소 하나로 합침 (#317, #226)

목록을 지도 영역 하나("이 지역 장소")로 합치면서 반경 선택과 기준점 따로의 조회를 없앴다. 따로 조회하던 규칙을 확인하던 테스트도 함께 지웠다. 시나리오 번호는 그대로 두고, 새 동작은 #317 번호로 확인한다. ([map-sheet.md](map/map-sheet.md))

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #226-S5: 기준점을 가운데로 한 영역을 따로 조회하고 응답을 담음, 같은 조건이면 다시 조회하지 않음 (`map-nearby-list`의 컨트롤러 테스트 6개) | 없음. 따로 조회가 없어서 확인 대상이 사라졌다. 지도 영역 조회와 그 오류·재시도는 #172-S16·S18과 #317-S8의 직접 확인 | 지도를 옮길 때 조회 응답이 뒤섞이지 않는 규칙은 지도 영역 조회(#172-S16)의 기존 확인에 맡긴다 |
| #226-S5: 반경 안의 장소만 가까운 순으로, 거리 글자와 함께, 위에 문구 (`nearbySheetView`) | `map-nearby-list`의 #317-S4 테스트(거리 붙이기·가까운 순·"이 지역 장소" 제목), `map-nearby`의 #317-S4 `placesByDistance` 테스트(거리가 같으면 이름순, 잘못된 좌표 제외) | 거리 글자의 올림·검색과 같은 값 확인(`map-nearby`의 #226-S5 테스트들)은 그대로 둔다 |
| #226-S6: 반경 500m·1km·3km, 한 단계 넓히기, "넓혀 보기" 안내, 반경 경계 판정(부동소수점 오차 포함) | 없음. 반경 선택과 반경으로 거르기를 없앴다 | 지도를 내 위치로 옮길 때 반지름 500m가 보이게 맞추는 것은 `boundsAround`의 #226-S7 테스트와 직접 확인 |
| #226-S7: 사각형 모서리의 반경 밖 장소를 화면에서 한 번 더 거름 | 없음. 반경으로 거르지 않고 지도 영역의 장소를 그대로 보인다 | 없음 |
| #226-S7: 잘렸을 때 목록 아래 안내, 원이 비어도 안내를 잃지 않음 | `map-nearby-list`의 #317-S8 잘림 테스트("N곳 이상", 안내 문구, 비었을 때 안내) | 없음 |
| #226-S5: 조회 중·실패·종류를 모두 끔 | `map-nearby-list`의 #317-S8 상태 테스트 | 없음 |
| #226-S9: 기준이 없으면 지도 영역을 거리 없이 "이 지역 장소 N곳" | `map-nearby-list`의 #317-S4 테스트(기준이 없을 때 서버 순서, 거리 없음) | 없음 |
| #226-S5: 목록 위 문구("내 주변 가까운 순", "내 위치에서 반경 500m · 6곳") | `map-nearby`의 #317-S3 `countHeading` 테스트(제목은 늘 "이 지역 장소", "N곳"·"N곳 이상") | 거리의 기준 이름을 문구에 쓰지 않는다 |
| #317-S6: 숨은 시트 버튼 글자("내 주변 목록 N곳") | `map-sheet-state`의 #317-S6 테스트를 새 글자("이 지역 장소 N곳", 한 번도 열지 않았거나 개수를 모르면 "이 지역 장소 보기")로 고침 | 없음 |

시트가 커질 때 내 위치 점이 영역 안일 때만 다시 맞추는 조건은 `map-place-canvas`의 #317-S4 `shouldRecenterOnGrow` 테스트로 확인한다.

자동 확인에서 빠지는 범위: 실제 지도에서 옮겨 둔 지도가 시트를 키워도 그대로 있는지, 지도 영역 조회가 오래 걸릴 때의 화면은 직접 확인한다.

## 커뮤니티 이미지의 도메인 테스트를 HTTP로 모음 (#361)

#361-S8·S9를 HTTP 시나리오(`MediaUploadScenarioTest`)로 확인하게 되어, 같은 판정을 보던 도메인 테스트 2개를 지웠다(#491 리뷰). 반려동물 자산을 `petId` 없이 다루는 400은 기존 #79-S1이 모든 미디어 API로 본다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `MediaAssetTest.communityImageHasNoPet`(#361-S8) | `MediaUploadScenarioTest.communityImageWithoutPet`(#361-S8)가 `petId` 없이 만들기·올리기·READY·상태·미리보기·썸네일·삭제와 `pet_id` 없음을 보고, `communityImageRejections`(#361-S9)가 다른 회원 403과 `petId`를 붙인 업로더 403을 본다 | `requireOwner`를 직접 호출했을 때의 예외 타입 |
| `MediaAssetTest.petRuleFollowsPurpose`(#361-S9) | `MediaUploadScenarioTest.communityImageRejections`(#361-S9)가 커뮤니티에 `petId` 400, 커뮤니티 음성 415, 답변 용도 `petId` 없음 400을 보고, `petHeaderCannotSupplyQuery`(#79-S1)가 다이어리 자산을 `petId` 없이 다루는 모든 API의 400을 본다 | 프로필 사진 용도에서 `petId`를 뺀 경우(같은 `belongsToPet` 규칙) |

## 다이어리 위치 검색 기반 제거 (#682)

다이어리 주소·장소명 검색을 중단해([결정](map/diary-location-search.md), #568) 검색 기반 코드와 그 테스트 8개를 지웠다. 확인하던 동작 자체가 없어져서 옮길 곳이 없다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `LocationSearchInputTest.validatesAndNormalizes`(#585-S1) | 없음. 검색 입력 검증 코드를 지웠다 | 없음 |
| `LocationSearchAccessTest.currentFamilyAccess`(#585-S1) | 검색 전용 서비스는 지웠지만, 같은 가족 접근 확인(`FamilyMapPinReadAccessAdapter`)을 쓰는 지도 핀 조회로 옮겼다. `MapPinScenarioTest.currentFamilySharesPins`(#19-S7)가 소유주·현재 가족 허용, 비가족 403, 가족에서 나간 뒤 403, 없는 아이 404를 본다. 탈퇴하면 가족에서 빠지는 것은 `WithdrawalScenarioTest`(#155-S21)가 본다 | 탈퇴한 회원의 토큰으로 핀을 조회하는 경로(탈퇴 전 토큰은 401로 막혀 가족 접근 확인까지 오지 않는다. `WithdrawalScenarioTest` #155-S2), `null` 입력의 검색 전용 400 |
| `LocationSearchAccessTest.remainsDisconnected`(#585-S4) | 없음. 공개 검색 API가 처음부터 없었고 기반도 지웠다 | 없음 |
| `LocationSearchBudgetTest.concurrentReservations`·`boundariesAndIndependentCommit`(#585-S2) | 없음. 호출 예산 테이블과 예약 코드를 지웠다 | 없음 |
| `LocationSearchBudgetTest.directCleanup`(#585-S3) | 없음. 예산 만료 정리를 지웠다 | 없음 |
| `LocationSearchExecutionTest.rejectsBeforeSending`(#585-S1)·`commitsBeforeSendingAndKeepsFailedAttempt`(#585-S2) | 없음. 검색 실행 서비스를 지웠다 | 없음 |

`HardDeleteWithdrawnMembersTest`의 #155-S14·#155-S20 테스트에서는 검색 카운터를 지우는지 보던 단언만 뺐다(#611). 회원·작성물 삭제와 롤백 확인은 그대로다.

기존 DB에 남은 `map_location_search_budget` 테이블은 기동 때 `db/map-location-search-budget-removal.sql`이 지운다. `LocationSearchBudgetRemovalTest`(#682-S1 [이관])가 테이블과 행을 미리 만든 DB에서 기동 설정을 두 번 실행해, 첫 실행에 예산 테이블만 지우고 다시 실행해도 다른 테이블과 행이 그대로인지 본다(#683 리뷰).

## 일상 홈의 "지난 오늘" 삭제 (#721)

사용자 결정으로 "지난 오늘"(같은 월·일의 지난 기록) 기능을 없앴다. 데모·서버 홈의 카드, 요약 API의 `onThisDay`·`today`와 함께 이를 확인하던 테스트도 지웠다. 기능이 없어져 옮긴 검사는 없다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #692-S1: `today`·`onThisDay`의 순서·`yearsAgo`·썸네일 (`DiarySummaryScenarioTest.familyReadsSummary`) | 같은 테스트가 응답에 `onThisDay`·`today`가 없는지 확인 | 없음 |
| #692-S2: 0건이면 `onThisDay: []` | 없음(필드가 없어짐) | 없음 |
| #692-S3 [경계]: 한국 날짜 `today`와 2월 29일의 지난 오늘 (`koreanDateAndLeapDay`) | 시나리오와 테스트를 지움 | 없음 |

설계 문서: [일상 홈 집계와 정원 나비 기억](garden/home-data.md)

## 데모 엽서의 하루 생성 제한 삭제 (#1002)

브라우저 데모의 하루 5장 제한을 없앴다. 서버의 하루 제한은 바꾸지 않았다.

| 기존 기준 | 새 확인 위치 | 남는 확인 범위 |
| --- | --- | --- |
| #12-S9: 데모 엽서는 하루 5장까지이고 한국 날짜의 자정에 갱신 (`frontend/tests/life.test.ts`) | 같은 파일의 "#12-S9 데모 엽서는 하루 생성 한도 없이 만든다"가 같은 시각에 6장이 모두 완성되는지 확인 | 데모의 한도 거절과 자정 갱신은 기능이 없어져 확인하지 않는다 |

## 위치정보 동의 철회 메일 양식 제거 (#828, PR #1097)

| 기존 검사 | 새 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| #828-S6: 철회 카드가 만드는 `mailto:`의 수신자·제목·본문, 저장 위치 삭제 선택, 가입 이메일과 10일 안내 (`frontend/tests/location-withdrawal-mail.test.ts`) | [메일 접수 계획](member/location-withdrawal-by-mail.md#회원이-보내는-메일)의 [직접] 확인에서 약관의 문의 이메일과 철회 안내를 확인한다. 메일 접수 뒤 운영자 처리와 권한은 `LocationConsentScenarioTest`의 #828-S6이 확인한다. | 철회 카드와 자동 메일 양식을 제거해 `mailto:` 생성과 자동 입력을 확인하지 않는다. 회원이 직접 작성한 메일의 발송과 수신은 자동화 범위에 없다. |

## 초대 코드는 소유주만 발급 (#1079)

초대 코드는 소유주만 만들고, 새로 만들면 그 반려동물의 예전 코드를 모두 지운다(#1079). 가족이 코드를 만들거나 한 반려동물에 살아 있는 코드가 둘 이상인 경우가 생기지 않아, 그 경우를 전제로 한 테스트 3개를 지웠다. 가족이 만든 코드가 나가기·내보내기·탈퇴 때 지워지는지는 #1079 전에 만든 코드처럼 저장소에 직접 넣어 계속 확인한다.

| 지운 테스트 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| `FamilyLeaveScenarioTest.issueFirstThenRemove`(#133-S18 `[동시성]`) | 가족은 발급할 수 없어 `FamilyInviteScenarioTest.issueInviteCode`(#133-S2)가 가족 발급 403을 본다. 내보낼 때 그 가족이 만든 코드가 지워지는지는 `FamilyLeaveScenarioTest.ownerRemovesFamily`(#133-S10)가 저장소에 직접 넣은 코드로 본다 | 가족의 발급이 먼저 잠근 뒤 내보내기가 기다렸다가 멤버십과 그 코드를 지우는 순서. 이제 가족 발급이 403이라 이 경합이 생기지 않는다 |
| `FamilyLeaveScenarioTest.removeFirstThenIssue`(#133-S18 `[동시성]`) | `FamilyInviteScenarioTest.issueInviteCode`(#133-S2)가 가족 발급 403을 본다. 내보낸 뒤 코드가 남지 않는지는 `FamilyLeaveScenarioTest.ownerRemovesFamily`(#133-S10)가 본다 | 내보내기가 먼저 잠근 사이 가족의 발급이 기다렸다가 403을 받는 순서. 가족이면 잠금 순서와 관계없이 403이라 따로 확인하지 않는다 |
| `FamilyInviteScenarioTest.sameMemberTwoCodesAtOnce`(#133-S19) | `FamilyInviteScenarioTest.issueReplacesCodesOfSamePet`(#1079-S1)이 새 코드를 만들면 예전 코드가 404인지 본다. 이미 가족인 회원의 409와 코드 행 유지는 `FamilyInviteScenarioTest.unusableCodes`(#133-S4)가 본다 | 같은 반려동물의 살아 있는 코드 두 개로 같은 회원이 동시에 가입하는 경우. 이제 반려동물마다 살아 있는 코드는 1개라 생기지 않는다. #1079 배포 전에 가족이 만든 코드가 남아 있는 최대 10분 동안만 가능하다 |

`FamilyInviteScenarioTest.issueDeletesExpiredCodesOfSamePet`(#133)는 지우지 않고 `issueReplacesCodesOfSamePet`(#1079-S1)으로 바꿨다. 만료된 코드만 지우던 동작이 예전 코드를 모두 지우는 동작으로 바뀌어, 다른 반려동물의 코드는 남고 거절된 발급은 코드를 지우지 않는다는 단언은 그대로 옮겼다.

## 캘린더 월 선택기 변경 (#233)

| 기존 검사 | 새 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| #233-S4의 브라우저별 기본 월 선택기 감지와 연월 입력 대체 (`frontend/tests/calendar-month.test.ts`) | 같은 파일에서 공통 월 선택기의 연도 입력과 유효한 연월 조합을 확인한다. 월 선택 창 열기·닫기와 월 이동은 [캘린더 조회 기준](diary/frontend-read.md#응답-표시-규칙)에 맞춰 브라우저에서 직접 확인한다. | 브라우저의 기본 월 선택 화면 지원 여부는 앱 선택기로 통일하면서 검사에서 빠진다. |

## 새 일기에서 건별 위치 공유 확인 제거 (#233, PR #1142)

| 기존 검사 | 남은 확인 위치 | 자동 확인에서 빠지는 범위 |
| --- | --- | --- |
| #938-S1의 첨부 조합·후보 좌표 변경 시 프런트엔드 공유 확인 무효화 (`frontend/tests/diary-photo-auto-location.test.ts`) | `DiaryAutoLocationScenarioTest`의 #938-S1은 기존 클라이언트가 확인한 사진의 위치 사용을 철회하면 서버가 다른 후보를 그대로 공유하지 않는지 확인한다. | 새 일기에서 가족 공유 확인을 받는 UI가 사라져 프런트엔드의 공유 확인 키 생성을 검사하지 않는다. |
| #938-S6의 공유 미리보기 요청, 생성 요청의 토큰·후보 전달, 명단 변경 응답 분류 (`frontend/tests/diary-write.test.ts`) | `DiaryAutoLocationScenarioTest`의 #938-S6은 명단 변경 시 기존 서버 요청이 거절되는지 확인한다. 프런트엔드는 `diary-write.test.ts`의 #938-S3에서 건별 공유 확인 없이 생성하고 기존 위치 공유를 해제하는 요청을, `diary-location-api.test.ts`의 #1120-S1에서 계정 동의 방식의 위치 저장 확인값을 검증한다. | 새 일기 작성의 건별 공유 미리보기와 명단 재확인 안내는 경로가 없어 검사에서 빠진다. |
