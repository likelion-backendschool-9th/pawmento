# 백엔드 예외 처리

백엔드에서 예외를 어디에 두고, 어떻게 HTTP 응답으로 바꾸는지 정한 규칙이다. 패키지와 의존 규칙 전체는 [백엔드 구조](backend-architecture.md)를 따른다. (#60)

## 핵심 원칙

- 도메인과 애플리케이션은 HTTP를 모른다. 예외에는 무엇이 잘못됐는지만 담고, 상태 코드는 담지 않는다.
- 도메인 예외와 애플리케이션 예외는 `global.exception`의 **기본 예외**를 상속한다.
- `global.error.GlobalExceptionHandler` 한 곳에서 기본 예외를 상태 코드와 공통 에러 형식(`code`, `message`)으로 바꾼다.
- `GlobalExceptionHandler`는 개별 도메인 예외를 import하지 않는다. import하면 `global`과 도메인이 서로를 참조한다.

## 흐름

```text
[domain]            Pet.edit()                       → InvalidPetNameException (RuleViolationException 상속)
[application]       EditPetService                   → PetNotFoundException (ResourceNotFoundException 상속)
[adapter.out]       PetPersistenceAdapter            → 기술 예외를 잡아 PetConcurrentModificationException (StateConflictException 상속)
                        ↓ 서비스와 컨트롤러는 잡지 않고 그대로 올린다
[global.error]      GlobalExceptionHandler           → 400·403·404·409 + ErrorResponse
```

## 기본 예외

`global.exception` 패키지에 둔다. 이 패키지에는 예외 클래스만 두고, HTTP 상태나 `ErrorCode`를 넣지 않는다.

| 기본 예외 | 뜻 | 응답 | 상속하는 예 |
| --- | --- | --- | --- |
| `RuleViolationException` | 입력값만 보고 판단할 수 있는 규칙 위반 | 400 `VALIDATION` | `InvalidPetNameException`, `InvalidCoordinatesException` |
| `PermissionDeniedException` | 요청한 사람에게 권한이 없음 | 403 `FORBIDDEN` | `NotPetOwnerException`, `NotPostAuthorException` |
| `ResourceNotFoundException` | 대상을 찾을 수 없음 | 404 `NOT_FOUND` | `PetNotFoundException`, `MemberNotFoundException` |
| `StateConflictException` | 입력은 맞지만 지금 저장된 상태 때문에 할 수 없음 | 409 `CONFLICT` | `DuplicateEmailException`, `PetHasRecordsException`, `PetConcurrentModificationException` |
| `ContentLimitExceededException` | 전송하는 내용이 크기 제한을 넘음 | 413 `VALIDATION` | `MediaSizeLimitExceededException`, `MediaContentLimitExceededException` |
| `UnsupportedFormatException` | 지원하지 않는 내용 형식 | 415 `VALIDATION` | `UnsupportedMediaFormatException` |
| `StorageUnavailableException` | 파일·메타데이터 저장소의 일시 장애 | 503 `STORAGE_UNAVAILABLE` | `MediaStorageUnavailableException`, `MediaPersistenceUnavailableException` |
| `RequestLimitExceededException` | 서버 자체 요청량 제한 초과 | 429 `RATE_LIMIT_EXCEEDED`, `Retry-After` | 검색 애플리케이션의 요청량 제한 하위 예외 |
| `ExternalServiceUnavailableException` | 외부 서비스 연결·설정·응답 실패 | 503 `EXTERNAL_SERVICE_UNAVAILABLE` | 검색 애플리케이션의 외부 서비스 장애 하위 예외 |
| `StoredDataInvalidException` | 이미 저장된 데이터가 도메인 규칙에 맞지 않아 복원하지 못함(요청자의 잘못이 아님) | 500 `INTERNAL_ERROR` | `StoredLocationInvalidException` |

- 400과 409는 "같은 입력을 언제 보내도 실패하는가"로 나눈다. 언제 보내도 실패하면 `RuleViolationException`(이름이 21자), 저장된 상태가 바뀌면 성공할 수 있으면 `StateConflictException`(이미 쓰는 이메일, 연결된 기록이 있어 삭제 불가, 다른 요청이 먼저 수정함)이다.
- 이름은 HTTP 용어(`BadRequest`, `Forbidden`)가 아니라 뜻으로 짓는다. 도메인이 응답 형태를 알지 않게 하기 위해서다.
- `PermissionDeniedException`은 Spring Security의 `AccessDeniedException`과 이름이 겹치지 않게 지었다.
- 이번 PR에서는 처음 정한 네 종류에 내용 크기·지원 형식·저장소 장애 세 종류를 추가하는 것을 제안한다. 미디어의 기존 413·415·503 계약을 유지하기 위해 작성 요청자가 승인한 확장 제안이다. 팀 전체의 기존 확정 규칙이라는 뜻은 아니며, 이번 PR의 문서·코드 리뷰와 머지로 채택 여부를 결정한다. (고침 #33: #62 공통 예외 규칙 적용 시 기존 미디어 응답 유지)
- `ContentLimitExceededException`, `UnsupportedFormatException`은 `RuleViolationException`을 상속한다. 전역 핸들러는 더 구체적인 예외를 골라 일반 400과 구분한다. `StorageUnavailableException`은 요청 규칙 위반과 구분해 `RuntimeException`을 직접 상속한다. 어댑터는 연결 장애·쿼리 타임아웃·잠금 대기 초과 같은 **일시적인 저장소 장애에만** 이 예외로 바꾼다(지도 어댑터 기준). 분류되지 않은 무결성 오류, 잘못된 저장소 호출(`InvalidDataAccessApiUsageException`), 프로그래밍 실수는 다시 시도해도 같은 결과이므로 바꾸지 않고 원인을 보존한 채 500으로 둔다. 기대한 유일 제약 위반은 기존처럼 409로 바꾼다. (고침 #72: PR #98 리뷰 반영)
- `StoredDataInvalidException`은 어댑터가 저장된 행을 도메인 객체로 복원하다 `RuleViolationException`을 만났을 때 원인을 cause로 보존해 감싼다. 감싸지 않으면 정상 조회 요청이 400 `VALIDATION`을 받고, 감싸도 전역 핸들러가 이 예외를 명시적으로 500으로 처리하지 않으면 Spring MVC가 cause의 400 핸들러를 따라간다. 응답 본문에는 예외 메시지와 원인을 넣지 않고 고정 안내만 쓰며, 원인은 `ERROR` 로그의 스택 트레이스로 남긴다. (고침 #72: PR #97 리뷰 반영)
- 이후 공통 예외를 더할 때도 이 문서를 고치는 PR에서 먼저 합의한다. 상태별·도메인별 예외를 공통 패키지에 계속 더하지 않는다.
- 기본 예외는 `abstract`로 두며 최상위는 `RuntimeException`을 상속한다. 메시지는 하위 예외의 생성자가 정하고, 기술 실패의 원인은 cause로 보존한다. 단, `RequestLimitExceededException`과 `ExternalServiceUnavailableException`의 사용자 응답 문구는 민감정보 보호를 위해 공통 핸들러가 고정하며 하위 예외 메시지를 노출하지 않는다. 아래 [요청 제한과 외부 서비스 장애](#요청-제한과-외부-서비스-장애-573)를 따른다. HTTP 상태·응답 코드는 예외에 넣지 않는다.

```java
// global/exception/RuleViolationException.java
public abstract class RuleViolationException extends RuntimeException {
    protected RuleViolationException(String message) {
        super(message);
    }
}
```

## 요청 제한과 외부 서비스 장애 (#573)

관련: [#573](https://github.com/likelion-backendschool-9th/pawmento/issues/573), [#568 Q2](https://github.com/likelion-backendschool-9th/pawmento/issues/568), [다이어리 검색 중단 결정](map/diary-location-search.md). 자체 요청 제한과 외부 서비스 장애를 구분하고, 민감한 요청·공급자 정보를 응답에 노출하지 않기 위한 계약이다. 진행 상태는 #573에서 관리한다.

### 요구사항

- #573-R1 자체 요청량 제한과 외부 의존 서비스의 사용 불가를 구분한다. 정상 빈 검색은 예외가 아닌 200 빈 목록이며, 외부 장애를 빈 결과로 숨기지 않는다.
- #573-R2 새 기본 예외 두 종류는 `global.exception`의 추상 클래스로 둔다. 최상위는 각각 `RuntimeException`을 직접 상속하며 `RuleViolationException`·`StateConflictException`·`StorageUnavailableException`의 의미를 넓히지 않는다.
- #573-R3 공통 핸들러는 기본 예외만 알고, 도메인별 하위 예외·공급자 SDK 예외를 import하지 않는다. 핵심 예외는 HTTP 상태·헤더·Spring 타입을 가지지 않는다.
- #573-R4 기존 공통 응답 구조 `{code, message}`를 유지하고 대기 시간은 429의 `Retry-After` 헤더로만 제공한다. 제한 초과를 외부 공급자에게 전달하지 않는다.
- #573-R5 메시지·로그·원인 출력에 검색어·좌표·키·토큰·원문 URL·공급자 응답을 넣지 않는다. 원본 원인은 내부 예외 체인에 보존하되 무조건 출력하지 않는다.
- #573-R6 기존 400/403/404/409/413/415/500과 저장소 503 계약은 유지한다. 모든 기존 외부 API·회원·엽서 오류를 이번에 새 예외로 일괄 전환하지 않는다.

### 새 기본 예외와 응답

| 기본 예외 | 의미와 허용 데이터 | HTTP 변환 | 고정 메시지 |
| --- | --- | --- | --- |
| `RequestLimitExceededException` | 서버가 계산한 유효한 재시도 대기 `Duration retryAfter`를 갖는다. 회원/전체 제한 이름·회원 ID·키·현재 사용량·요청 값을 담지 않음 | 429, `RATE_LIMIT_EXCEEDED`, `Retry-After` | 요청이 많아요. 잠시 후 다시 시도해 주세요. |
| `ExternalServiceUnavailableException` | 필수 공급자 키 미설정·네트워크·시간 초과·상위 서비스의 거부/사용 불가 등 외부 의존 실패. 안전한 내부 메시지와 원본 cause를 보존할 수 있음 | 503, `EXTERNAL_SERVICE_UNAVAILABLE` | 외부 서비스에 연결하지 못했어요. 잠시 후 다시 시도해 주세요. |

두 응답은 공통 핸들러가 위 고정 문구를 사용한다. 하위 예외의 `getMessage()`나 공급자 메시지를 응답에 복사하지 않는다. 공통 응답 본문에 `details`, 공급자 코드/이름, 남은 쿼터, 사용자 식별자를 추가하지 않는다. 두 응답 모두 `Cache-Control: no-store`를 내린다. (고침 #573: 검색 계획 Q2의 응답·헤더·보호 규칙 구체화)

요청량 예외의 보호 생성자는 대기 시간이 null이거나 0·음수면 `IllegalArgumentException`으로 거부한다. 이는 클라이언트 입력 오류가 아닌 서버의 제한 계산 오류이므로 400으로 바꾸지 않는다. 하위 예외는 서버 측 예약 결과로만 대기 시간을 만든다.

`Duration`은 자바 표준 시간 값이며 HTTP 표현은 공통 웹 핸들러가 맡는다. 양의 대기 시간을 초 단위로 올림해 최소 1인 십진 정수 문자열을 `Retry-After`에 넣는다. 1나노초→`1`, 1초→`1`, 1.1초→`2`다. 나노초 전체 변환·부동소수점 계산 대신 초와 나머지를 사용하고, 올림 결과가 `long` 범위를 넘는 값은 생성 시 잘못된 서버 값으로 거부한다. 헤더에 HTTP-date·음수·소수·클라이언트 제공 문자열을 쓰지 않는다. 표준은 HTTP-date 또는 음수가 아닌 정수 초를 허용하지만 우리 계약은 양의 정수 초로 제한한다.

외부 서비스 장애 503에는 `Retry-After`를 추정해서 넣지 않는다. 공급자 헤더를 그대로 전달하지도 않는다. 기존 `StorageUnavailableException`의 `503 STORAGE_UNAVAILABLE`은 독립적으로 유지한다. 제한용 카운터 DB 장애 등 저장소 실패는 기존 저장소 예외 의미로 처리하고, 외부 호출 허용으로 우회하지 않는다. 검색 화면은 어느 503이든 기존 위치·초안을 유지하되 세션 만료나 가족 접근 회수로 처리하지 않는다.

### 계층별 책임

- **도메인/애플리케이션:** 자체 제한 결과는 해당 도메인의 `application.exception` 하위 예외로, 외부 호출의 기술 실패는 어댑터가 해당 애플리케이션 예외로 변환한다. 이번 공통 문서는 공급자·호출 제한 알고리즘·한도 값을 결정하지 않는다.
- **외부 어댑터:** 필수 공급자 키 미설정과 문서화한 네트워크/타임아웃·공급자 인증/쿼터/5xx·예상하지 못한 응답 실패만 외부 서비스 예외로 변환한다. 공급자의 429가 곧 우리 회원의 자체 제한 429인 것은 아니므로 `ExternalServiceUnavailableException`으로 분류한다. NPE·잘못된 내부 메서드 인자·프로그래밍 오류를 일괄 잡아 일시 외부 장애로 포장하지 않는다. 키 미설정은 외부 요청 전에 감지하여 같은 503으로 처리하고 외부 호출은 하지 않는다. 잘못된 요청은 외부 전송 전에 기존 입력 검증으로 처리한다. (고침 #573: 키 미설정의 503 분류를 #560-S4와 통일 — #560은 지금 중단, #568)
- **공통 웹:** `GlobalExceptionHandler`가 두 기본 예외를 명시적으로 처리하고 `ErrorCode`에 두 코드를 추가한다. 429는 `ResponseEntity`로 상태·헤더·본문을 함께 생성한다. 필터에서 이 예외를 내릴 필요가 생기면 기존 resolver 위임 방식을 따르며 별도 도메인 advice를 만들지 않는다. 이번 첫 구현의 호출 지점은 컨트롤러 이후 경계로 제한한다.
- **프론트:** 429의 헤더를 안전한 유효 정수인지 확인한 뒤 대기 안내에 사용할 수 있다. 잘못되거나 없는 헤더는 일반 재시도 안내로 처리하며 서버의 제한을 프론트에서 결정하지 않는다. 429·503 모두 기존 선택 위치·본문·첨부를 보존하고 자동 재검색/재저장을 하지 않는다. 공통 HTTP 클라이언트가 4xx/5xx를 자동 재시도하도록 바꾸지 않는다.

### 원인 보존과 로그

429는 정상적인 요청 제한이므로 `ERROR`/스택 트레이스를 남기지 않는다. 관측이 필요하면 횟수만 집계하고 회원 식별자·검색어·좌표는 지표 라벨이나 로그에 넣지 않는다.

새 외부 장애 503의 세부 분류 기록은 외부 어댑터가 맡는다. 어댑터는 변환 지점에서 고정 문구와 `CONFIG_MISSING`, `CONNECTION`, `TIMEOUT`, `AUTHENTICATION`, `QUOTA`, `UPSTREAM_5XX`, `INVALID_RESPONSE` 중 하나만 `WARN`으로 기록한다. 분류 값은 어댑터 내부의 고정 enum/상수로 정하고 공급자 메시지에서 만들지 않는다. 기본 예외에 분류 필드를 추가하거나 공통 핸들러에서 하위 예외·cause 타입을 분석하지 않는다. 키 미설정은 cause 없이 `CONFIG_MISSING`으로 기록할 수 있다.

공통 핸들러는 새 외부 장애 503을 응답으로만 변환하고 중복 로그를 남기지 않는다. 이 경로에서는 `ERROR`나 스택 트레이스를 기록하지 않는다. 어댑터도 원본 throwable을 logger 인자로 전달하거나 `getMessage()`·`toString()`·stack trace를 출력하지 않는다. 원인 체인에는 요청 URL·응답 본문·키가 포함될 수 있으므로 cause는 내부 원인 보존·검증에만 사용한다. 운영에서도 원문 출력으로 전환하지 않으며, 기존 저장소 503·500의 원인 로그 규칙을 새 외부 예외에 복사하지 않는다. (고침 #573: 분류 전달 없이 어댑터 WARN 기록으로 책임·수준 확정)

기존 ‘기술 실패의 원인은 cause로 보존’ 원칙은 유지한다. 새 외부 예외에 한해 **보존과 출력 범위를 분리**하는 규칙이다. 어댑터·HTTP 클라이언트·APM에서 이미 출력한 원문을 전역 핸들러가 지울 수는 없으므로, 실제 외부 호출 구현 PR에서도 요청/응답 로깅을 확인한다.

### 시나리오와 구현 순서

| 번호 | 방법 | 확인할 결과 |
| --- | --- | --- |
| #573-S1 | 테스트 | 도메인 하위 요청량 예외가 429·RATE_LIMIT_EXCEEDED·고정 본문·올림한 Retry-After·no-store로 변환됨. 공통 계층이 구체 도메인 예외를 import하지 않음 |
| #573-S2 | 테스트 | 외부 장애 하위 예외가 503·EXTERNAL_SERVICE_UNAVAILABLE·고정 본문·no-store로 변환되고 추정 Retry-After 없음. 키 미설정도 같은 503이며 외부 요청 없음. 기존 저장소 503은 STORAGE_UNAVAILABLE을 유지 |
| #573-S3 | 테스트 | [보안] 하위 메시지·cause URL/응답에 테스트용 검색어·좌표·키가 있어도 새 두 오류의 응답·헤더·로그에 없음. 원본 cause 체인은 보존. 어댑터는 허용된 분류만 WARN으로 남기고 핸들러는 중복 로그 없음 |
| #573-S4 | 테스트 | [경계] Duration null/0/음수·올림 오버플로 값은 서버 값 오류로 거부. 양의 서브초/정수초/나머지초의 정수 헤더와 기존 공통 매핑 회귀 |

공통 핸들러의 새 정상 매핑 두 검사와 보안·경계 검사를 중심으로 확인한다. 기존 `GlobalExceptionHandler`의 입력·저장소·데이터 복원 검사 결과와 관련 테스트를 재사용하고, 오류 필드별로 테스트를 늘리지 않는다. 새 공개 API는 없다.

1. 공통 예외 계약과 공급자·한도 결정은 별개로 관리한다. 공통 예외 추가는 문서 PR 합의가 선행되어야 한다.
2. 별도 구현 하위 이슈/PR에서 기본 예외·ErrorCode·핸들러와 관련 자동 검사를 추가한다. 기존 map/엽서/회원의 외부 실패 계약을 한꺼번에 바꾸지 않는다.
3. 다이어리 위치 검색은 중단했다([결정](map/diary-location-search.md)). 두 기본 예외는 검색 전용이 아니므로 남기고, 이후 요청 제한이나 외부 의존이 필요한 기능이 하위 예외로 연결한다. (고침 #568: 다이어리 위치 검색 중단)

공통 예외 계약만으로 키·요금·공급자 저장 조건·일 5,000회 같은 예산 값이 확정되거나 운영 요청 제한이 활성화되지는 않는다. 실제 계정·기기 QA는 #565에서 별도로 진행한다.

참고: [RFC 6585 §4](https://www.rfc-editor.org/rfc/rfc6585.html#section-4)의 요청량 제한 상태와 [RFC 9110 §10.2.3](https://www.rfc-editor.org/rfc/rfc9110.html#section-10.2.3)의 Retry-After 의미·문법을 따른다. RFC가 이 프로젝트의 구체 제한값·저장 방식·자동 재시도를 정하는 것은 아니다.

## 도메인 예외와 애플리케이션 예외

| 종류 | 위치 | 기준 | 예 |
| --- | --- | --- | --- |
| 도메인 예외 | `<도메인>/domain/exception` | 도메인 객체 하나로 판단할 수 있는 규칙 위반 | 이름 길이, 미래 생일, 작성자가 아님 |
| 애플리케이션 예외 | `<도메인>/application/exception` | 저장소나 유스케이스 흐름이 있어야 알 수 있는 실패 | 찾을 수 없음, 이메일 중복, 동시 수정, 연결된 기록이 있어 삭제 불가 |

- "찾을 수 없음"은 도메인 객체가 스스로 판단할 수 없으므로 애플리케이션 예외다.
- 예외 이름은 `<무엇이 잘못됐는지>Exception`으로 짓는다: `InvalidPetNameException`, `NotPostAuthorException`.
- 사용자에게 보여 줄 문구는 예외 생성자에 둔다. 같은 문구를 서비스나 핸들러에 다시 쓰지 않는다. 단, `RequestLimitExceededException`과 `ExternalServiceUnavailableException`은 공통 핸들러의 고정 문구를 사용한다. 하위 예외의 내부 메시지를 사용자에게 노출하지 않기 위한 예외 규칙이다. (고침 #573: 고정 응답 문구의 적용 범위 명시)

```java
// pet/domain/exception/InvalidPetNameException.java
public class InvalidPetNameException extends RuleViolationException {
    public InvalidPetNameException() {
        super("이름은 1~20자로 입력해 주세요.");
    }
}

// pet/domain/Pet.java
public void edit(Long requesterId, String name, ...) {
    if (!ownerId.equals(requesterId)) {
        throw new NotPetOwnerException();
    }
    if (name == null || name.isBlank() || name.length() > 20) {
        throw new InvalidPetNameException();
    }
    ...
}
```

## 계층별 규칙

| 계층 | 하는 일 | 하지 않는 일 |
| --- | --- | --- |
| `domain` | 규칙 위반을 도메인 예외로 던진다 | `IllegalArgumentException` 등 자바 표준 예외로 규칙 위반을 알리기 |
| `application.service` | 유스케이스 실패를 애플리케이션 예외로 던진다. 도메인 예외는 잡지 않고 그대로 올린다 | 도메인 예외를 잡아 다른 예외로 바꾸기 |
| `adapter.out` (`persistence`와 외부 API 등 모든 출구) | JPA·외부 API 같은 기술 예외를 잡아 애플리케이션 예외로 바꾸거나, 포트 계약대로 값(예: `Optional.empty()`)으로 돌려준다 | 기술 예외를 서비스까지 올리기 |
| `adapter.in.web` | 업무 예외를 포장하지 않는다. 웹 입력 오류는 같은 어댑터의 `exception`에 두고 공통 기본 예외를 상속한다. MVC 전 필터는 resolver에 위임하고 입력 스트림 보조 객체는 자신의 I/O만 변환할 수 있다 | 도메인별 `@RestControllerAdvice` 만들기 (로그인 실패 401과 커밋 시점 낙관적 락은 [아직 정하지 않은 것](#아직-정하지-않은-것) 참고) |
| `global.error` | 기본 예외와 공통 요청 오류(`@Valid` 실패, JSON 형식 오류)를 응답으로 바꾼다 | 개별 도메인 예외 import, `IllegalArgumentException`을 400으로 한꺼번에 바꾸기 |

- `IllegalArgumentException`을 400으로 한꺼번에 바꾸지 않는 이유: 라이브러리나 프로그래밍 실수에서 나온 예외까지 사용자 입력 오류로 보이게 된다. 이런 예외는 500으로 남겨 로그에서 찾을 수 있게 한다.
- 우리가 만든 예외 중 기본 예외를 상속하지 않은 것은 500으로 응답한다. Spring MVC 표준 예외(경로 변수 타입 오류, 없는 경로 등)는 Spring이 400·404 같은 상태로 바꾸지만, 본문은 `ErrorResponse`가 아니라 Spring Boot 기본 형식이다.

## 로그

- 규칙 위반·권한·미존재·충돌·내용 크기·형식 오류(4xx)는 정상 요청 실패이므로 `ERROR`로 남기지 않는다. 남기더라도 `DEBUG`나 `INFO`로 남긴다.
- 저장소 장애(503)는 원인을 보존해 `ERROR`로 남기고 응답에는 하위 예외가 정한 안내만 쓴다. cause 메시지·경로·SQL을 응답에 복사하지 않는다.
- 500은 원인을 찾을 수 있게 스택 트레이스와 함께 `ERROR`로 남긴다.
- 500 응답 본문에는 예외 메시지나 클래스 이름 같은 내부 정보를 넣지 않는다.
- 외부 API 키, 토큰, 비밀번호 같은 값은 로그에 남기지 않는다.

## 다른 선택지와 고르지 않은 이유

#60에서 비교한 선택지 중 고르지 않은 것이다.

| 선택지 | 고르지 않은 이유 |
| --- | --- |
| 웹 어댑터가 도메인 예외를 import하고, 도메인별 핸들러가 HTTP로 바꿈 | 도메인마다 핸들러를 두고 예외를 하나씩 등록해야 한다 |
| 지금 규칙 유지: 서비스가 도메인 예외를 잡아 애플리케이션 예외로 바꿈 | 서비스마다 `try/catch`가 늘고, 규칙을 피하려고 업무 규칙을 서비스로 옮기는 일이 생긴다(pet의 소유자 확인) |
| `GlobalExceptionHandler`가 각 도메인 예외를 직접 import | `global`과 도메인이 서로를 참조하고, 도메인을 더할 때마다 `global`을 고쳐야 한다 |

고른 방식(공통 기본 예외)의 위험은 공통 패키지가 커지고 도메인이 HTTP 의미를 알게 되는 것이다. 이름을 뜻으로 짓고, 기본 예외는 합의된 의미만 두고, 더할 때 먼저 합의해서 줄인다.

## 아직 정하지 않은 것

- 로그인 실패(`InvalidCredentialsException`, 401)를 기본 예외로 다룰지. `global.security`의 응답 흐름(`SecurityErrorResponder`)과 함께 정한다.
- Spring MVC 표준 예외(경로 변수 타입 오류, 필수 파라미터 누락, 없는 경로 등)도 `ErrorResponse` 형식으로 맞출지.
- 트랜잭션 커밋 시점에 나는 낙관적 락 예외(`ObjectOptimisticLockingFailureException`)를 어디서 바꿀지. 영속성 어댑터의 `save()` 밖에서 나면 어댑터가 잡을 수 없다.

## 미디어 전환 범위 (#33)

미디어는 `domain/exception`, `application/exception`으로 예외를 나누고 기존 `MediaViolation`, 포트에 있던 `MediaUploadException`·저장/검증 예외, `MediaUploadExceptionHandler`를 제거한다. 서비스는 도메인 예외를 포장하지 않는다. 파일 수신 실패 시 상태 정리를 위한 catch는 유지하고 정리 뒤 같은 예외를 올린다. 작업자는 검증 실패 사유와 재시도를 DB 작업에 기록한다. 검증 실패 사유 코드는 애플리케이션 예외의 `reason`으로 별도 보관한다.

파일·DB 어댑터는 기술 실패를 애플리케이션 예외로 바꾸며, 낙관적 잠금은 충돌로 바꾼다. 임의의 프로그래밍 오류를 입력 오류나 저장소 장애로 일괄 포장하지 않는다. 트랜잭션 커밋 시점 낙관적 잠금 처리 위치는 여전히 위 미결 사항이다.

기존 미디어 핸들러의 multipart 용량·파싱 오류 매핑은 전역 핸들러로 옮겨 413/400과 공통 본문을 유지한다. 미디어의 필수 `petId`는 컨트롤러·업로드 필터의 공통 raw query 파서가 검증하며, 누락·잘못된 값·중복은 웹 입력 예외 `InvalidMediaRequestException` → `RuleViolationException` → `GlobalExceptionHandler`를 거쳐 400 `VALIDATION`과 공통 본문으로 변환한다. 이는 `@ModelAttribute` 바인딩이나 모든 MVC 필수 쿼리 오류를 전역 처리한다는 뜻은 아니다. 다른 도메인의 필수 쿼리·경로 변수 오류 형식과 회원·반려동물 전용 핸들러 전환은 별도 범위다. (고침 #79: 미디어 쿼리 전용 검증 경로 명시)

### HTTP 입력 경계 허용 제안 (#33, PR #64)

아래 웹 경계 처리는 기존의 “웹은 예외를 잡지 않는다” 규칙에 대한 이번 PR의 제한된 허용 제안이다. 채택 여부와 다른 도메인 적용 범위를 공통 구조 문서와 함께 검토한다. 웹 전용 예외는 `media/adapter/in/web/exception`에 두며 application에 HTTP 파트·Origin·헤더 규칙을 넣지 않는다. 필터 단계의 catch는 전역 응답 처리 위임이고, 입력 스트림 보조 객체의 catch는 웹 I/O 실패 변환이다. 이 범위는 도메인/애플리케이션 업무 예외를 웹에서 다시 매핑하는 것을 허용하지 않는다. 저장소 내부 키·variant 같은 서버 계약 오류는 일시 저장소 장애로 포장하지 않으며 작업은 원본을 보존한 FAILED로 남긴다. 기술 장애는 원인 throwable과 작업 문맥을 ERROR로 기록하고 재시도한다.


### 위치 동의 철회의 HTTP 조건부 요청 (#597)

전체 철회 DELETE의 If-Match 조건 실패는 기존 409 업무 충돌과 구분하여 웹 계층이 412 `PRECONDITION_FAILED`로 변환한다. 회원 애플리케이션은 잠금/게이트 안의 원자적 세대 비교 결과 `STALE_CONSENT_REVISION`을 반환하며 HTTP 헤더·상태를 참조하지 않는다. 새 공통 기본 예외나 도메인별 advice를 추가하지 않고 기존 StateConflictException의 409 매핑도 바꾸지 않는다. 고정 본문과 재시도·구 API 전환 범위는 [전체 위치 철회 계약](diary/location-consent-revocation.md#공통-회원-동의와-api-경계)을 따른다. 동일한 멱등 키를 다른 세대에 쓰는 요청은 409이고, 이미 처리한 같은 요청은 기존 결과를 재현할 수 있다. (고침 #597: If-Match 조건 실패 응답을 RFC 9110에 맞춤)
