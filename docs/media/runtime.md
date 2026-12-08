# 미디어 백엔드 실행과 현재 경계

[업로드 설계](upload.md)의 파일 수신·검증·미리보기·미사용 정리를 구현한다. 프론트엔드 데모 저장은 아직 API와 연결하지 않는다.

## 실행 환경

- Java 21, PostgreSQL, Linux의 SecureDirectoryStream·POSIX 권한을 지원하는 파일 시스템을 사용한다.
- 로컬 실행과 미디어 테스트에는 `ffmpeg`, `ffprobe`, `prlimit`가 PATH에 있어야 한다. Ubuntu/Debian에서는 `apt-get install ffmpeg util-linux`로 준비한다. Docker 이미지와 CI는 이 도구를 설치한다. 파서 자원 제한 단위 테스트는 Python 3도 사용한다(애플리케이션 실행에는 불필요).
- `PAWMENTO_MEDIA_ROOT`는 Docker에서 `/var/lib/pawmento/media`, 로컬 기본값은 실행 폴더의 `.local/media`다. 공개 정적 경로로 연결하지 않는다.
- `pawmento.media.parser.ffmpeg`, `.ffprobe`로 도구 경로를 지정할 수 있다. `.timeout-seconds`는 실행 1회의 벽시계 제한(기본 30초, 최대 60초)이다. 자식 프로세스에 가상 메모리 1GiB·CPU 25초·출력 파일 16MiB·열린 파일 64개 제한을 적용한다. 파서 표준 출력은 64KiB까지 읽는다.
- 음성 서비스본 변환만 CPU 기본 45초·실제 경과 시간 기본 60초를 사용한다. `pawmento.media.parser.audio-conversion-cpu-seconds`와 `.audio-conversion-timeout-seconds`로 조정하며 환경 변수는 `PAWMENTO_MEDIA_PARSER_AUDIO_CONVERSION_CPU_SECONDS`, `PAWMENTO_MEDIA_PARSER_AUDIO_CONVERSION_TIMEOUT_SECONDS`다. 각각 1~60초이고 CPU 예산은 경과 시간 이하여야 한다. 기본 경과 시간이 상한이므로 60초 초과가 필요하면 코드·실행 자원을 검토한다. 이미지·ffprobe·서비스본 재검사는 기존 CPU 25초와 `.timeout-seconds`를 사용한다.
- 작업은 기본 2초, 정리는 60초 간격으로 확인한다. `pawmento.media.worker.enabled=false`로 자동 처리를 끄며, `.delay-ms`, `.cleanup-delay-ms`로 간격을 변경한다.

도구는 셸 없이 고정 옵션으로 실행한다. 입력 컨테이너와 로컬 파일 프로토콜만 허용한다. [FFmpeg](https://ffmpeg.org/ffmpeg.html)·[ffprobe](https://ffmpeg.org/ffprobe.html) 공식 문서를 따른다. FFmpeg 빌드·라이선스는 배포판 패키지 기준으로 관리하며 Java 코드에 바이너리를 포함하거나 링크하지 않는다.

## 위치 데이터와 DB 로그

- 앱의 Hikari 연결은 `logServerErrorDetail=false`로 JDBC 예외의 실패 행 상세를 숨긴다. 이것만으로 PostgreSQL 서버 로그까지 보호되지는 않는다.
- 공통 `compose.yaml`의 DB와 `backend/compose.yaml`의 로컬 DB는 `log_error_verbosity=terse`, `log_parameter_max_length=0`, `log_parameter_max_length_on_error=0`, `log_statement=none`, `log_min_error_statement=panic`으로 실패 행·바인딩 값·SQL 본문을 로그에서 제외한다. 기본 오류 메시지는 유지하며 `log_line_prefix`의 `%e`로 SQLState도 남긴다. [PostgreSQL 로그 설정](https://www.postgresql.org/docs/18/runtime-config-logging.html)을 따른다.
- `compose.prod.yaml`은 공통 DB 명령을 상속한다. 기존 DB에도 명령 변경을 적용하려면 해당 Compose 구성으로 DB 컨테이너를 재생성해야 하므로 짧은 DB 재시작이 발생한다. 기존 데이터 볼륨은 유지하며 `down -v`는 사용하지 않는다. 배포 워크플로의 `up -d --no-build`도 변경된 DB 명령을 적용한다.
- Testcontainers는 같은 Compose 명령으로 시작하고, 실제 후보 CHECK 위반으로 앱 출력과 DB 컨테이너의 서버 로그 모두에서 좌표 비노출을 검사한다. 외부 PostgreSQL을 사용하는 환경은 서버 관리자가 같은 로그 정책을 적용해야 한다. 설정 변경은 이미 기록된 과거 로그를 삭제하지 않는다.

## 검증과 저장

1. 수신 뒤 PROCESSING과 검증 작업을 같은 DB 트랜잭션으로 저장한다. 작업자는 10분 임대와 토큰으로 처리하고, 파일 I/O는 DB 트랜잭션 밖에서 수행한다.
2. 수신 크기·SHA-256·실제 시그니처·컨테이너·트랙·코덱과 전체 디코딩을 검사한다. 이미지 최대 4천만 픽셀, 음성 최대 5분, 입력·서비스본 최대 15MiB다. 영상·여러 트랙·미지원 코덱·손상 파일을 거부한다.
3. JPEG는 JPEG, PNG/WebP는 PNG 서비스본과 최대 512px JPEG 썸네일을 만든다. EXIF 방향을 보정하고 원본 메타데이터를 복사하지 않는다. WebM/Ogg의 Opus, MP4의 AAC, MP3 음성은 메타데이터를 복사하지 않는 M4A/AAC·128kbps·48kHz·모노 서비스본으로 변환한다. 입력은 기존 허용 범위에서 모노·스테레오를 받으며 기존 READY 파일을 일괄 변환하지 않는다.
4. 서비스본은 서버 생성 키로 CREATE_NEW 저장한 뒤 실제 메타데이터와 함께 READY로 갱신한다. 원본은 제거하고 사용자에게 제공하지 않는다. 형식 오류는 REJECTED와 안전한 실패 코드로 기록한다.
5. 원본 정리까지 마친 작업만 DONE이 된다. 재시작 시 임대 만료 후 처리하며, 일시 장애는 지수 간격(최대 1시간)으로 재시도한다. 시도 수·오류 종류를 DB에 남긴다. FFmpeg stderr는 최대 16KiB까지 보존하며, 식별된 형식 오류만 REJECTED로 분류한다. I/O·알 수 없는 종료·타임아웃은 원본을 보존해 계속 재시도한다. 내부 계약·프로그래밍 오류는 자동 재시도 없이 FAILED로 남기고 원본을 보존하며, 운영자가 원인을 확인하거나 사용자가 취소할 수 있다. READY는 정리 실패로 되돌리지 않는다.

종료 코드 137(SIGKILL)·152(SIGXCPU)만 stderr 형식 오류 키워드보다 먼저 재시도 장애로 분류한다. 128 초과 전체를 신호로 간주하지 않으며 FFmpeg AVERROR의 183/187 등도 기존 stderr/입출력 오류 분류를 따른다. 식별된 형식 오류는 REJECTED이고, 없는 파일의 254 등 실행 장애는 재시도한다. 종료 코드만으로 CPU 제한이나 OOM을 확정하지 않는다. 파서의 안전한 진단에는 단계·실패 종류·종료 코드·적용 CPU/경과 시간 제한·경과 시간·수집 가능한 CPU 시간이 담긴다. 시간 초과는 강제 종료 전에 CPU 시간을 한 번 수집하며, 인터럽트도 종료 정리 전에 수집을 시도한다. 제공되지 않으면 null이고 원래 장애를 유지한다. `waitFor`가 종료 코드를 반환한 경로는 이미 프로세스가 회수되어 CPU 시간을 수집할 수 없으므로 `cpuMillis=null`이다. 이 경우 종료 코드·`elapsedMillis`·적용 제한을 참고하고 CPU 제한/OOM/외부 종료 구분에는 커널·cgroup 등 실행 환경의 근거를 추가로 확인한다. VALIDATE 작업의 현재 시도 번호가 3 이상이고 이번 실패가 TIMEOUT/ABNORMAL_EXIT이면 `MEDIA_VALIDATION_BUDGET_RETRY` WARN을 추가한다. 자산 ID와 작업의 attempts/상태/다음 실행 시각을 대조해 반복 PROCESSING을 확인한다. 원본 경로·stderr 전문을 추가 경고에 넣지 않으며 경고만으로 재시도를 중단하거나 자산을 거부하지 않는다. 상세 계약과 검증 범위는 [음성 안정화 계획](audio-validation.md)을 따른다.

원본 이미지는 단일 프레임만 지원한다. (고침 #893: [MPF JPEG 계획](jpeg-mpf.md)의 유효한 2-JPEG 컨테이너만 예외로 분리하고 각 JPEG의 단일 프레임·전체 디코딩·합산 픽셀을 검사한다. 이 경우 첫 EOI 뒤에는 MPF 인덱스가 가리키는 보조 JPEG만 허용하고 그 밖의 데이터는 거부한다.) PNG의 청크 길이·CRC·IEND 뒤 데이터와 APNG 청크, WebP의 RIFF 길이·애니메이션 청크, JPEG의 EOI 뒤 데이터를 검사하고 전체 원본 프레임 수와 디코딩을 확인한다. 다중 프레임과 뒤따르는 데이터는 거부하고 허용된 메타데이터는 서비스본에서 제거한다.

입력은 `tmp/uploads`, 파서 작업 공간은 `tmp/work`, 서비스본·썸네일은 `files`에 둔다. 최종 저장 뒤 DB 갱신 결과가 불명확하면 파일을 즉시 지우지 않는다. 고아 정리 시 자산과 작업 토큰을 확인해 회수한다. 늦게 도착한 이전 임대 결과는 취소·새 임대 결과를 덮어쓰지 못한다.

## 조회와 취소

상태 응답은 신고값 declared 필드와 검증된 `mimeType`, `sizeBytes`, `durationMs`, `width`, `height`, `previewPath`, `thumbnailPath`를 구분한다. 물리 경로·저장 키·체크섬·GPS는 반환하지 않는다.

| 경로 (`/api/v1` 생략) | 동작 |
| --- | --- |
| GET/HEAD `/media/{assetId}/preview?petId={petId}` | 미연결·유효 기간 내 READY의 업로더용 서비스본 |
| GET/HEAD `/media/{assetId}/thumbnail?petId={petId}` | 같은 권한의 이미지 썸네일 |
| DELETE `/media/{assetId}?petId={petId}` | 미연결 파일 삭제 예약 202. 중복 삭제는 멱등 처리 |

매 요청마다 pet 입력 포트로 실제 소유자와 업로더를 검사한다. 정확한 MIME·길이, nosniff, private/no-store와 안전한 파일명을 사용한다. [Spring MVC Resource Range 처리](https://docs.spring.io/spring/reference/web/webmvc/mvc-range.html)로 음성 206/416을 지원하며 HEAD는 본문을 보내지 않는다. 시작한 전송과 이미 받은 바이트는 회수하지 않는다.

## 다이어리 첨부 연결 (#32)

첨부 CRUD는 DiaryAttachmentJpaEntity·복합 식별자·JpaRepository로 처리하고 DiaryEntryPersistenceAdapter가 부모와 첨부 출력 포트를 함께 구현한다. 기존 diary_attachments의 ID·순서·FK를 유지하며 교체 시 기존 엔티티 삭제를 flush한 뒤 새 연결을 저장한다. JPA가 테이블을 먼저 만든 신규 DB에도 초기화 SQL로 기존 제약을 보장한다. 구형 record_id 컬럼 이관 뒤에도 제약 이름은 남으므로, 부모 FK와 순서 유니크는 이름 대신 대상 컬럼·참조/삭제 정책 등 정의를 확인해 중복 추가를 막는다. (고침 #32: 부모·첨부 영속성 통합과 구형 제약 중복 방지)

- 생성·수정 `attachmentIds`는 최대 5개이며 중복은 거부한다. 파일당 기존 15MiB 제한으로 전체는 최대 75MiB다. 수정 생략은 유지, 빈 배열은 해제이며 content 명시적 null은 400이다. 본문 없는 첨부 일기는 가능하지만 둘 다 없는 최종 상태는 거부한다.
- 부모 version 검사·부모 행 잠금 후 관련 자산을 ID 순서로 잠그고 첨부 관계·참조 수·삭제 작업을 같은 트랜잭션에서 변경한다. 유지 자산은 참조를 해제하지 않고 순서만 바꾼다. 마지막 참조만 삭제 예약하며 물리 파일 I/O는 기존 작업자가 수행한다.
- GET/HEAD `/diaries/{diaryId}/attachments/{assetId}?petId=...`와 `/thumbnail`은 현재 아이 접근·실제 첨부 관계를 검사한다. 음성 Range·HEAD와 private/no-store를 제공하고 미연결 미리보기를 우회하지 않는다.
- 첨부 참조 수가 0이거나 서비스 상태를 사용할 수 없으면 목록·상세는 해당 첨부를 `available=false`, 파일/썸네일 URL을 null로 반환하고 나머지 일기는 계속 조회한다. 파일 직접 열람은 계속 거부한다. 유지·순서 변경은 참조 수를 복구하지 않으며, 해제 시 이미 0인 참조는 감소시키지 않고 실제 부모 연결이 모두 사라진 경우에만 삭제 예약한다.
- 연결할 자산의 업로더·아이·용도는 상태 엔티티를 남기지 않는 일괄 identity 조회로 먼저 확인한다. 없는 자산과 접근할 수 없는 자산은 같은 404이며, 전체 사전 검사를 통과한 뒤에만 ID 순서로 자산 행을 잠근다.
- 현재 권한은 실제 pet 소유자 범위이며 가족 열람이 구현된 것은 아니다. 프론트 연결·지도/GPS는 후속이다. 질문 답변 첨부는 아래 절을 따른다. 요청 의미·시나리오는 [첨부 계획](../diary/attachments.md)을 따른다.

## 정리와 후속 연결

- 만료 PENDING(10분), 중단 UPLOADING(15분), REJECTED, 미연결 READY(24시간)를 삭제 예약한다. 자산 잠금 아래 참조 수·참조 확인 포트를 검사한다.
- 물리 삭제 실패는 DELETING과 작업을 유지하고 재시도한다. 없는 파일 삭제는 성공이며 DELETED는 미완료 업로드 한도에서 제외한다.
- 24시간 지난 미추적 파일만 회수한다. READY와 현재 작업 파일을 보존하며 오래된 파서·multipart 임시 파일도 정리한다.
- diary는 첨부 테이블·참조 획득/해제·부모 권한 파일 경로를 연결한다. 참조 확인 어댑터는 실제 diary 첨부와 참조 수를 모두 확인하며 물리 삭제 직전에도 재검사한다. question 첨부·가족 권한과 참조 수 불일치의 자동 복구는 아직 구현하지 않았다.
- 위치 동의 정책·프론트 GPS 제거 확정 전 `locationConsent.granted=true`는 409로 거부하며 GPS 후보는 추출하지 않는다.
- 실제 모바일 녹음·재생, 배포 프록시·볼륨 유지와 외부 테스터 수용 전 백업·복구는 별도 환경 검증 대상이다. 악성코드 백신 도입을 뜻하지 않는다.

## 예외 처리

[#62 공통 예외 규칙](../backend-exceptions.md)을 적용한다. 도메인의 값·소유권·상태 오류는 `domain/exception`, 조회 실패·작업 흐름·저장소 장애는 `application/exception`에 둔다. 서비스는 도메인 예외를 다른 예외로 바꾸지 않으며, 파일·DB 기술 예외는 출력 어댑터에서 변환한다. 업로드 실패 정리와 검증 작업 재시도 catch는 유지한다.

미디어 전용 HTTP 핸들러 없이 `GlobalExceptionHandler`가 공통 기본 예외를 변환한다. 기존 400/403/404/409와 413(용량)/415(형식)/503(저장소) 상태 및 `{code, message}` 계약을 유지한다. 입력 크기·형식과 저장소 장애 공통 예외 세 종류의 확장도 같은 문서에 반영했다. 회원·반려동물 예외 전환은 별도 범위다.

## 경로·정책 설정 (#33 리뷰 반영)

`POST /media/uploads?petId={petId}`는 별도 세션 테이블 대신 업로드 세션 역할을 하는 PENDING 자산을 만든다. 반환된 assetId는 수신·검증·READY·삭제까지 같은 자산을 가리킨다. 이후 `/media/{assetId}?petId={petId}` 경로는 그 자산에 대한 조회·삭제다. 이는 별개의 세션 ID와 자산 ID를 혼용한 것이 아니다. 지도(#63)와 동일하게 도메인별 루트를 따르며, 반려동물은 필수 petId 쿼리로 지정한다. 커뮤니티 글 이미지는 petId 없이 쓴다. 기존 중첩 경로는 제공하지 않는다. 업로드 필터는 multipart 파싱을 유발하지 않도록 raw query에서 petId를 읽고, 있으면 양의 정수 하나인지와 소유권을, 없으면 assetId로 자산을 읽어 업로더·용도를 확인한다. 중복·잘못된 값은 파싱 전에 거부한다. (고침 #361: 커뮤니티 용도는 petId 없음)

- `pawmento.media.lifecycle.session-ttl=10m`: 세션 수명
- `pawmento.media.lifecycle.unattached-ttl=24h`: READY 이후 미연결 수명
- `pawmento.media.lifecycle.upload-timeout=15m`: 중단 수신 회수 기준
- `pawmento.media.lifecycle.work-lease=10m`: 작업 임대
- `pawmento.media.lifecycle.max-open-uploads=5`: 업로더별 미완료 수신·검증·정리 한도

임대·재시도 간격·상태는 작업 도메인이 결정한다. 기본 재시도는 지수 간격, 최대 1시간이며 저장소 장애는 횟수만으로 원본을 거부하거나 삭제하지 않는다. 완료된 READY는 미완료 한도에서 제외한다. 원본 정리가 남은 READY·실패 파일·DELETING은 실제 정리 전까지 한도를 차지한다. READY 보관은 별도 24시간 수명으로 제한한다. 이것은 볼륨 전체 용량 제한을 대체하지 않는다.

다중 Range GET은 길이를 Spring의 Resource 변환기에 맡기며 HEAD에만 전체 길이를 설정한다. 생성·수신·상태 조회는 동일 조회 스냅샷 `GetMediaUploadResult`를 재사용하고, 미리보기는 종류를 포함한 `GetMediaPreviewQuery` 하나, 삭제는 `DeleteMediaUploadCommand`를 받는다.

## 공통 규칙 제안과 적용 범위

불변 정책/작업 전달 record 허용, 생성·수신에서 동일 조회 스냅샷 `GetMediaUploadResult` 재사용, 웹 필터/입력 I/O 경계의 제한된 처리는 이번 PR의 공통 규칙 변경 제안이다. 기존에 이미 확정된 규칙을 그대로 따른 부분과 구분하며 공통 구조 문서에서 함께 검토한다. 공통 예외 3종 확장도 같은 제안 범위다. API의 도메인별 루트는 예외를 제안하지 않고 기존 규칙을 그대로 적용한다.

## petId 입력과 임시 샘플 정리

생성·상태 조회·GET/HEAD 미리보기·썸네일·삭제 컨트롤러와 파일 수신 필터는 `MediaQueryParameters.fromQuery`와 `RawQuery` (고침 #141: 미지원 키의 인코딩은 검사하지 않고 petId는 부호 없는 십진수만 허용)로 URL의 raw query에서만 `petId`를 읽는다. `@ModelAttribute`·`@Valid` DTO 바인딩을 사용하지 않으며 HTTP 헤더·JSON 본문·multipart 필드로 필수 쿼리를 채울 수 없다. 유효한 쿼리와 상충하는 헤더는 무시한다. 누락은 반려동물 없는 요청으로 읽고, 반려동물 용도의 자산이면 400 `VALIDATION`이다(고침 #361: 커뮤니티 용도는 petId 없음). 빈 값·0 이하·숫자가 아닌 값·Long 범위 초과·잘못된 인코딩·중복(디코딩 후 같은 키 포함)은 400 `VALIDATION`과 공통 `{code, message}`로 응답한다. 파일 수신은 필터가 `getParameter*`를 호출하지 않고 multipart 파싱 전에 쿼리·소유권을 검사한다. 전역의 필수 쿼리 오류 처리 정책을 새로 정한 것은 아니다. (고침 #79: 쿼리 전용 검증과 헤더 우회 차단 반영)

PR #64에서 임시 `com.pawmento.record`·`com.pawmento.memory` 샘플과 `/records`·`/memories` API를 제거했다. Java record 값 타입이나 diary/question/map 데이터 모델을 제거하는 뜻은 아니며 기존 DB 테이블 삭제 작업도 포함하지 않는다. 실제 `diaryId`의 의미와 diary→map 경계는 [다이어리](../diary/README.md#도메인-경계)·[지도](../map/README.md#다이어리-연동-경계)를 따른다. (고침 #80: 샘플 제거 상태와 실제 도메인 연결)


## 질문 답변 첨부

- question의 첨부 CRUD도 기존 테이블과 복합키를 보존한 JPA 엔티티·리포지토리로 처리하며 QuestionAnswerPersistenceAdapter가 답변·첨부 포트를 함께 구현한다. question은 QUESTION_ANSWER_ATTACHMENT 파일만 연결한다. 기존 미디어 입력 포트에 목적 문자열을 추가했고 기존 생성자는 DIARY_ATTACHMENT 기본값을 유지한다.
- 연결·교체·삭제는 답변·질문 완료·진행·미디어 참조 수·삭제 작업과 같은 트랜잭션이다. 실제 질문 첨부 연결도 미디어 정리/직접 삭제의 참조 검사에 포함한다.
- 인증 원본/Range/HEAD: `/api/v1/questions/answers/{answerId}/attachments/{assetId}/content?petId=`. 이미지 썸네일은 `/thumbnail`이다. 부모 접근·실제 연결 검사 후에만 파일을 연다. 소유자 범위이며 가족·프론트 연결은 후속이다.
- 일반 첨부 CRUD의 JdbcTemplate 직접 사용은 제거한다. 스키마/기존 데이터 이관 SQL과 검증용 JDBC는 별도 용도이며 계속 사용한다. (고침 #31: 질문 첨부도 JPA 저장소로 전환)
- 요청·응답·제한은 [질문 첨부 계약](../question/question-flow.md#사진음성-첨부-연결-계약)을 따른다.
