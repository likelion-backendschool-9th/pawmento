# 백엔드 테스트 Spring 컨텍스트 공유

관련 이슈: [#353](https://github.com/likelion-backendschool-9th/pawmento/issues/353) (상위 [#219](https://github.com/likelion-backendschool-9th/pawmento/issues/219))

## 한눈에
- 끝나면: 백엔드 전체 테스트에서 Spring 컨텍스트가 새로 뜨는 횟수가 80회에서 40회 이하로 줄고, `./gradlew test`가 develop보다 빨리 끝난다. 테스트 동작과 시나리오 번호는 그대로다.
- 결정 필요: 없음
- 규모: 8단계. 단계마다 서브 이슈와 PR 하나다.

## 지금 상태

측정과 집계는 develop `5dc80b2a` 기준이다. 실행 측정은 원격 Docker에서 develop `905c364c` 위 #632로 했다.

- 전체 테스트 중 컨텍스트가 80번 새로 떠서, 테스트 클래스 시간 합계 26.6분 중 12.4분(47%)을 썼다.
- `@SpringBootTest` 파일 109개가 설정 조합으로 갈린다. 실행 측정에서는 64가지였고, 그중 55가지를 클래스 하나만 쓴다. 소스를 정적으로 묶으면 50가지이고 그중 40가지가 클래스 하나뿐이다. 정적 집계는 상속한 설정과 필드 모양 일부를 못 보므로 실제보다 적게 나온다.
- 조합 수(80회)가 조합 종류(64가지)보다 많은 것은 캐시에서 밀려난 컨텍스트를 다시 띄우기 때문이다. 테스트는 JVM 2개로 나눠 돌고(`maxParallelForks = 2`), JVM마다 컨텍스트를 16개까지만 들고 있다(`spring.test.context.cache.maxSize=16`). 둘 다 `backend/build.gradle`의 `test` 설정에 있다.

갈리는 원인을 종류별로 세면 다음과 같다.

| 원인 | 파일 수 | 내용 |
| --- | --- | --- |
| `@MockitoSpyBean`·`@MockitoBean` | 35개(spy 30, mock 11, 겹침 있음) | 서로 다른 타입 54가지를 바꾼다. 가장 많은 것은 `ReadMediaFilePort` spy 5개, `QuestionProgressStorePort`·`QuestionAnswerStorePort` spy 각 4개다. 나머지 대부분은 파일 하나만 쓴다 |
| `Clock` 바꾸기 | 22개 | 클래스마다 둔 `@Primary` Clock 설정 9가지(그중 `DiaryScenarioTest.Time`을 diary 8개가 함께 씀), Mockito로 바꾼 Clock 6개(question) |
| 테스트별 중첩 설정 `@Import` | 14가지 | Clock 말고도 가짜 메일·소셜 로그인 설정, 동시성 훅 설정이 클래스마다 있다 |
| properties | 25가지 조합 | 공통인 `jwt-secret`에 worker 끄기(미디어 54개, 엽서 16개)와 기능 스위치(`family-sharing-enabled`, `snapshot-images.enabled` 등)가 섞이고, 같은 값이라도 순서가 다르면 다른 조합이 된다 |
| `webEnvironment = RANDOM_PORT` | 3개 | 실제 포트를 여는 테스트 |

정적 집계로 줄어드는 정도를 미리 보면 다음과 같다(50가지 기준). worker 설정만 맞추면 39가지, Clock 설정만 맞추면 41가지, 둘 다 맞추면 31가지다. 여기에 Mockito 빈까지 하나로 모으면 23가지까지 내려간다. JVM마다 16개 안에 들어오면 밀려나서 다시 뜨는 일이 없어진다.

## 1. 공통 테스트 설정 (#353-R1)
Spring 컨텍스트가 필요한 테스트는 공통 어노테이션 하나로 같은 설정을 쓴다. 테스트가 따로 두는 설정은 컨텍스트를 실제로 바꿔야 하는 것만 남긴다.

#353-S1 컨텍스트 수 [명령]
- Given 공통 설정으로 모두 옮긴 브랜치
- When  원격 Docker에서 백엔드 전체 테스트를 돌린다
- Then  JUnit XML의 `Started … in … seconds` 줄이 40회 이하다(develop은 80회)

#353-S2 동작 유지 [명령]
- Given 같은 브랜치
- When  전체 테스트 수와 시나리오 번호별 테스트 수를 develop과 비교한다
- Then  두 수가 develop과 같다
- Then  실패는 원격 환경 때문에 원래 실패하던 `AccessiblePetScenarioTest`(#85-S18, 프론트 파일 없음)와 `MediaUploadScenarioTest`(stereo, 미디어 처리 느림)뿐이다

#353-S5 다시 갈라지지 않음 [테스트]
- Given 공통 어노테이션을 쓰지 않고 `@SpringBootTest`를 붙인 테스트 클래스가 있다
- When  재발 방지 검사를 돌린다 (고침 #661: ArchUnit 라이브러리 대신 클래스패스 스캔으로 만들었다. 이유는 `정한 것`에 있다)
- Then  검사가 실패하고 그 클래스 이름을 보여 준다
- Then  예외 목록(스키마 이관, 외부 실연동)에 있는 클래스는 통과한다
- Then  worker를 켜는 변형을 만들면, 그 변형을 쓰는 클래스가 `TestClock`을 필드로 가질 때 검사가 실패하게 한다. 이 경우는 `TestClock` 빈이 없어 주입에서 이미 실패하므로, 이 검사는 실패 이유를 읽기 쉽게 보여 주는 용도다 (고침 #661: worker 변형을 만들지 않아 검사할 대상이 없다. 변형을 만드는 PR에서 이 검사를 더한다)

## 2. 시간 단축 (#353-R2)
줄어든 컨텍스트만큼 백엔드 테스트 시간이 줄어든다.

#353-S3 CI [명령]
- Given 도메인별 PR
- Then  CI `Backend test`가 통과한다

#353-S4 실행 시간 [명령]
- Given 같은 원격 Docker 환경과 같은 `testForks`
- When  develop과 이 브랜치에서 `./gradlew test`를 차례로 돌린다
- Then  이 브랜치가 더 짧다. 두 시간을 PR 본문에 적는다

## 범위 밖
- 테스트 수를 줄이거나 합치는 일. #472와 #305의 서브 이슈에서 다룬다.
- JVM 수와 캐시 크기(`testForks`, `cache.maxSize`) 조정. 컨텍스트 수를 줄인 뒤에도 메모리가 문제면 따로 본다(#584 참고).
- 컨테이너 공유와 병렬 실행. #228에서 다룬다.

## 작업 순서

단계마다 PR 하나다. 각 단계는 그 도메인 테스트만 공통 설정으로 옮기고, 테스트 메서드의 입력값·단언·시나리오 번호는 바꾸지 않는다. 다만 Clock을 바꾸던 파일은 시각을 넣는 방법이 바뀌어 메서드 본문도 고친다. Mockito Clock을 쓰던 테스트는 `when(clock.instant()).thenReturn(x)`를 `clock.setInstant(x)`로 바꾸고, 고정 시각 설정을 쓰던 테스트는 같은 시각을 넣는 `@BeforeEach`를 더한다.

1. 공통 설정을 만들고 question을 옮긴다 (#654) — S2, S3
   - 공통 어노테이션 `@PawmentoSpringTest`: `@SpringBootTest`, `@Import(TestcontainersConfiguration.class, TestClockConfiguration.class)`, `@ExtendWith(TestClockResetExtension.class)`, 공통 properties를 한 곳에 둔다. properties는 `jwt-secret`과, `정한 것`대로 worker를 끄는 `pawmento.media.worker.enabled=false`, `pawmento.postcard.worker.enabled=false`다.
   - 공통 Clock `TestClock`: 기본은 실제 시각을 따른다. 테스트가 `setInstant`로 바꾼 시각은 공통 어노테이션에 넣은 JUnit 확장 `TestClockResetExtension`이 `afterEach`에서 실제 시각으로 되돌린다. 확장은 `SpringExtension.getApplicationContext(context).getBeanProvider(TestClock.class).ifAvailable(TestClock::reset)`로 되돌린다. 그래서 `TestClock`이 없는 컨텍스트에 확장이 들어가도 아무것도 하지 않고 넘어간다. 테스트가 직접 되돌리지 않아도 다음 테스트가 앞당겨진 시각을 이어받지 않는다. 지금 `member/MutableClock`과 클래스마다 있는 `TestClock`·`MovableClock`을 이것으로 바꾼다.
   - 공통 spy 목록: 여러 테스트가 spy하는 포트를 공통 어노테이션에 타입 단위 `@MockitoSpyBean(types = …)`로 모은다. 도메인을 옮길 때마다 그 도메인의 spy 타입을 더한다. 공통 목록이 spy하는 타입은 어떤 테스트도 `@MockitoBean`으로 다시 바꾸지 않는다. 같은 빈을 두 번 바꾸면 어느 쪽이 적용될지 모호해지기 때문이다. 그런 테스트는 공통 spy에 `doReturn(…).when(port)…`로 필요한 응답만 정한다.
   - question은 Mockito Clock 6개와 spy 9개 파일이 몰려 있어 공통 설정의 모양을 가장 먼저 확인할 수 있다.
   - 파일: `backend/src/test/java/com/pawmento/support/` 아래 새 파일, `question/**/*Test.java`
   - 확인: `./gradlew test --tests 'com.pawmento.question.*'`
2. pet (#655) — S2, S3
3. family (#656) — S2, S3
4. postcard (#657) — S2, S3
5. report·community·media·architecture·support (#658) — S2, S3
6. member (#659) — S2, S3
7. map (#660) — S2, S3
8. diary와 재발 방지 검사 (#661) — S1, S2, S3, S4, S5
   - diary가 마지막이므로 이 PR에서 전체 측정(S1, S4)을 한다.
   - 모든 도메인을 옮긴 뒤라야 통과하므로 재발 방지 검사(S5)도 이 단계에서 더한다.

각 단계의 확인은 `./gradlew test --tests 'com.pawmento.<도메인>.*'`로 한다. Docker가 필요하므로 원격에서 바꾼 테스트 클래스만 돌린다. 원격 Docker 전체 테스트는 S1·S4를 잴 때만 돌리고, 돌리기 전에 원격 `docker ps`로 다른 pawmento 테스트 컨테이너(#472의 커버리지 측정 등)가 없는지 본다.

member·map·diary를 뒤로 둔 것은 보류 중인 #472가 이 세 도메인의 테스트 파일을 고치기 때문이다. #472가 고칠 시나리오가 있는 `@SpringBootTest` 파일은 `HardDeleteWithdrawnMembersTest`(#155-S14), `MapPinScenarioTest`(#19-S5), `DiaryLocationPersistenceAdapterTest`·`DiaryLocationScenarioTest`(#44-S6), `DiaryAttachmentScenarioTest`(#32-S9·S10·S11), `AttachmentJpaSchemaScenarioTest`(#32-S9), `FamilyRecordingAccessScenarioTest`·`FamilyRecordingConcurrencyTest`·`OwnerRecordDeletionScenarioTest`(#33-S20)다. 이 계획은 대부분 클래스 머리의 어노테이션과 필드만 바꾸고 #472는 테스트 메서드를 고친다. 다만 Clock을 바꾸던 파일은 이 계획도 메서드 본문을 고친다. 위 파일 중에서는 `DiaryScenarioTest.Time`의 고정 시각을 쓰는 `DiaryLocationScenarioTest`·`DiaryAttachmentScenarioTest`에 `@BeforeEach`가 더해진다. 그래서 나중에 병합하는 쪽은 머리와 함께 이 메서드도 맞춰야 한다. `DiaryLocationPersistenceAdapterTest`에도 `diary_location`을 비우는 `@BeforeEach`가 더해진다 (고침 #661: 이 테스트는 `diary_location` 전체 행 수를 단언하는데, diary 테스트와 컨텍스트를 함께 쓰면서 그 테스트들이 남긴 행까지 세어졌다. 클래스가 `@Transactional`이라 지운 행은 롤백된다).

## 정한 것
- 공통 설정은 미디어·엽서 worker를 기본으로 끈다(`pawmento.media.worker.enabled=false`, `pawmento.postcard.worker.enabled=false`). 지금 `@SpringBootTest` 109개 중 미디어 worker를 끄는 파일이 54개, 끄지 않는 파일이 55개다. 끄지 않던 테스트 중 worker가 실제로 필요한 것만 worker를 켜는 공통 변형 하나를 쓴다. 이유: Clock을 앞당기는 테스트와 컨텍스트를 함께 쓰려면 worker가 꺼져 있어야 하고(아래 참고), worker가 필요한 테스트는 적을 것으로 본다. (고침 #661: 모든 도메인을 옮기는 동안 worker가 꼭 필요한 테스트가 없어 변형을 만들지 않았다. 미디어 작업이 필요한 테스트는 예약 worker를 켜지 않고 `processNext()`를 직접 부른다. worker가 필요한 테스트가 생기면 아래 항목대로 변형을 만든다)
- worker를 켜는 변형에는 `TestClock`을 넣지 않고 실제 Clock을 쓴다. 같은 JVM의 컨텍스트들은 파일 경로(`PAWMENTO_MEDIA_ROOT`)를 함께 쓴다. 그리고 worker는 `Clock - 24시간`보다 오래되고 자기 DB에 없는 파일을 지운다. 그래서 worker가 켜진 컨텍스트에서 시각을 앞당기면, 다른 컨텍스트가 올린 파일까지 지울 수 있다. 시각을 되돌려도 지운 파일은 돌아오지 않고, 깨지는 쪽이 다른 클래스라 실행 순서에 따라 가끔만 드러난다. 그래서 이 변형에서는 시각을 바꿀 수 없게 막는다.
- worker 변형은 `@PawmentoSpringTest`를 메타 어노테이션으로 쓰지 않는 별도 어노테이션 `@PawmentoWorkerSpringTest`로 만든다. 메타 어노테이션의 `@Import`는 뺄 수 없어서, 위에 쌓으면 `TestClock`이 그대로 들어오기 때문이다. 이 어노테이션에는 `@SpringBootTest`, `@Import(TestcontainersConfiguration.class)`, `jwt-secret`, worker를 켜는 properties만 둔다. Clock은 운영 `TimeConfig`의 빈을 쓰고, 공통 spy 목록과 되돌리기 확장은 넣지 않는다.
- 실제 포트를 여는 `RANDOM_PORT` 테스트도 공통 어노테이션을 쓰고 `@PawmentoSpringTest(webEnvironment = RANDOM_PORT)`로 웹 환경만 바꾼다. worker 변형 `@PawmentoWorkerSpringTest`도 같은 `webEnvironment` 속성을 둔다. 웹 환경이 달라 컨텍스트는 따로 뜨지만, 공통 properties·시계·spy를 함께 써서 설정 기준이 하나로 유지된다.
- 새 테스트가 다시 갈라지지 않게 재발 방지 검사를 더한다(#353-S5). 컨텍스트를 일부러 따로 쓰는 테스트는 예외 목록에 올린다. (고침 #661: ArchUnit 라이브러리를 더하지 않고, 기존 `architecture/` 검사처럼 Spring 클래스패스 스캔과 reflection으로 `SharedSpringTestContextArchitectureTest`를 만들었다. 새 의존성 없이 직접·메타 `@SpringBootTest`를 모두 찾을 수 있기 때문이다)

## 가정
- 아무 동작도 바꾸지 않은 spy는 실제 빈을 그대로 부른다. 그래서 어떤 테스트가 쓰지 않는 포트를 공통 spy 목록에 넣어도 그 테스트의 결과는 같다. `@MockitoSpyBean`은 기본으로 테스트가 끝날 때마다 spy를 초기화한다(`MockReset.AFTER`).
- `@MockitoBean`(mock)은 실제 빈을 아무것도 하지 않는 가짜로 바꾸므로 공통 목록에 넣지 않는다. 외부 주소 조회·공공데이터·메일처럼 mock으로 바꾸는 포트는 도메인 단계에서 하나씩 본다. 테스트용 가짜 구현이 이미 있으면 그것을 쓰고, 없으면 spy로 바꾼 뒤 필요한 응답만 정한다. 그래도 바꿀 수 없으면 그 테스트는 따로 컨텍스트를 쓰고 PR 본문에 이유를 적는다.
- 컨텍스트를 일부러 따로 쓰는 테스트는 그대로 둔다: 스키마 이관 테스트(`*SchemaUpgradeTest`), 외부 실연동(`PublicDataLiveSyncTest`).
- 테스트를 줄이거나 옮기지 않으므로 `docs/testing-coverage.md`는 고치지 않는다. 옮기는 테스트가 생기면 그 PR에서 적는다.

## 참고
- 프로젝트는 Spring Boot 4.1.2, Spring Framework 7.0.10을 쓴다(`spring-boot-dependencies-4.1.2.pom`의 `spring-framework.version`).
- Spring Framework 7.0.10의 `@MockitoSpyBean`은 테스트 클래스·상위 클래스·인터페이스의 타입 단위에 둘 수 있고, 그때는 `types`로 spy할 타입을 준다. 메타 어노테이션으로 써서 여러 빈을 한 번에 spy할 수도 있다(`spring-test-7.0.10-sources.jar`의 `MockitoSpyBean.java` javadoc).
- Spring 테스트 컨텍스트 캐시는 설정 클래스, properties, `@Import`, Mockito 빈 바꾸기를 모두 키로 쓴다. 이 중 하나라도 다르면 컨텍스트를 새로 띄운다.
- `TestcontainersConfiguration`은 컨텍스트마다 새 DB를 쓴다. 그래서 컨텍스트를 함께 쓰게 된 테스트 사이에서 데이터가 섞일 수 있다. 공통 설정으로 옮긴 뒤 다른 테스트의 데이터에 기대어 깨지는 테스트가 나오면, 데이터를 다른 회원·반려동물로 나눈다([테스트를 합칠 때](testing.md#테스트를-합칠-때)와 같은 방식).
- `TestcontainersConfiguration`의 주석대로, Clock을 실제보다 앞당기는 테스트는 worker를 꺼야 한다. 켜 두면 캐시에 남은 컨텍스트의 worker가 다른 테스트가 올린 파일을 오래된 것으로 보고 지울 수 있다. 미디어 정리는 `clock.instant().minus(Duration.ofHours(24))`보다 오래된 고아 파일을 찾는다(`CleanupMediaService.java`).
- spring-test 7.0.10의 `SpringExtension.getApplicationContext(ExtensionContext)`는 public static이라 JUnit 확장에서 테스트의 컨텍스트를 꺼낼 수 있다.
- 같은 빈 이름에 Mockito 바꾸기가 두 번 걸리면 spring-test 7.0.10의 `BeanOverrideRegistry`는 경고 로그만 남기고 진행한다.
