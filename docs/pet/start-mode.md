# 첫 반려동물 등록에서 시작 모드 선택

관련 이슈: [#888](https://github.com/likelion-backendschool-9th/pawmento/issues/888) · [등록·수정 화면](management-screen-form.md) · [0마리 최초 설정 #626](home-entry.md) · [프로필 사진 필수 #627](profile-photo.md#627-프로필-사진-필수-등록-및-유지)

## 한눈에

- 끝나면: 함께하는 아이가 0마리인 실제 계정이 `/pets/new`에서 아이를 소개한 뒤, 데모와 같은 "어떤 공간에서 시작할까요?" 단계에서 일상 또는 기억의 정원을 고른다. 고른 모드로 등록되고 그 모드의 홈으로 간다.
- 결정 필요: 없음. 아래 [정한 것](#정한-것)
- 규모: 3단계(백엔드 PR 1, 프론트 PR 1)

## 1. 등록 API의 시작 모드 (#888-R1)

`POST /api/v1/pets`가 선택 필드 `mode`(`ACTIVE`·`GARDEN`)를 받아 등록과 같은 트랜잭션에서 저장한다. 생략하거나 `null`이면 지금처럼 `ACTIVE`다. (고침 #888: 등록 시 모드는 항상 `ACTIVE`였음)

#888-S1 기억의 정원으로 등록 [테스트]
- Given 회원 A가 검증을 마친 프로필 사진 asset을 가지고 있다
- When  `POST /api/v1/pets`에 이름·종류·사진과 `"mode":"GARDEN"`을 보낸다
- Then  201과 응답의 `mode: "GARDEN"`을 받는다
- Then  `GET /api/v1/pets/{petId}`의 `mode`도 `"GARDEN"`이다
- When  다른 사진으로 `mode` 없이 등록한다
- Then  201과 `mode: "ACTIVE"`다

#888-S2 잘못된 모드 [테스트]
- Given 회원 A가 검증을 마친 프로필 사진 asset을 가지고 있다
- When  `mode`를 `"PARK"`, `"garden"`, `""`로 각각 보낸다
- Then  모두 400 `VALIDATION`이고 `GET /api/v1/pets`에 아이가 늘지 않는다
- Then  사진 asset은 어느 반려동물에도 연결되지 않아, 같은 사진으로 다시 등록할 수 있다
- When  이미 아이 등록에 쓴 사진으로 `"mode":"PARK"`를 보낸다
- Then  기존 아이를 돌려주는 200이 아니라 400 `VALIDATION`이다. 모드는 사진을 잠그기 전에 검사한다

#888-S3 같은 사진으로 다시 보낸 등록 [테스트]
- Given 회원 A가 사진 P와 `"mode":"GARDEN"`으로 등록했다
- When  응답을 받지 못해 같은 사진 P로 `"mode":"ACTIVE"`를 담아 다시 보낸다
- Then  200과 처음 등록한 아이를 받고, `mode`는 `"GARDEN"` 그대로다

## 2. 첫 등록 화면의 모드 선택 단계 (#888-R2)

함께하는 아이가 0마리인 실제 계정의 `/pets/new`는 아이 소개 다음에 데모와 같은 모드 선택 단계를 보여 주고, 고른 모드를 등록 요청에 담는다. 아이가 한 마리 이상으로 확인되면 지금처럼 모드 단계 없이 등록한다. 들어온 경로(`/welcome`에서 왔는지, 주소로 바로 왔는지)는 보지 않는다. (고침 #888: 이슈는 `/pets/new` 직접 진입을 추가 등록으로 봤지만, 0마리 계정은 어느 경로로 와도 첫 등록이라 마리 수로 가른다)

#888-S4 첫 등록에서 기억의 정원 선택 [테스트·직접]
- Given 함께하는 아이가 0마리인 실제 계정이 `/welcome`에서 '처음 기록해요'를 눌러 `/pets/new`에 왔다
- When  이름·종류·사진을 채우고 '다음'을 누른다
- Then  등록 요청 없이 "어떤 공간에서 시작할까요?" 단계가 나온다. 일상("함께하는 오늘을 기록해요")·기억의 정원("그리운 아이의 추억을 간직해요") 카드와 "선택한 공간은 나중에 반려동물 관리에서 바꿀 수 있어요." 안내가 데모와 같은 모양으로 보인다
- Then  모드를 고르기 전에는 '이 공간에서 시작하기'가 눌리지 않는다
- When  기억의 정원을 고르고 '이 공간에서 시작하기'를 누른다
- Then  등록 요청 본문에 `"mode":"GARDEN"`이 담기고, 등록과 선택 저장이 끝나면 기억의 정원 홈으로 간다

#888-S5 등록 실패 [테스트·직접]
- Given 0마리 계정이 모드 선택 단계에 있다
- 모드 선택 단계에는 '아이 소개로 돌아가기'를 두지 않는다. 화면이 데모와 같아야 해서다. (고침 #897: 데모 화면에 없는 복귀 버튼을 빼고 데모와 같게 함)
- When  모드를 골라 시작했는데 등록이 실패한다(서버 400·일시 오류)
- Then  모드 선택 단계에 오류가 보이고, 다시 누르면 같은 모드로 다시 보낸다. 사진은 #627의 재사용 규칙대로 다시 올리지 않는다
- When  등록 요청을 보내기 전 사진 준비(전처리·업로드·서버 검증)에서 실패한다(사진을 디코딩하지 못함, 서버가 사진을 거부함 등)
- Then  오류 안에 '사진 다시 선택'이 보인다. 누르면 이름·종류·출생 정보와 고른 모드는 그대로 두고 아이 소개 단계로 돌아가 사진만 비워진다. 등록 요청의 실패(서버 400 등)와 로그인 만료에는 보이지 않는다 (고침 #897: PR #952 리뷰, 저장되지 않은 것이 확실하고 사진을 바꿔야 하는 오류에서만 돌아갈 수 있게 함)
- When  등록 요청이 서버에 닿았는지 알 수 없어 등록 결과를 확인하지 못한 상태(`unconfirmed`)가 된다
- Then  모드 카드를 누를 수 없다. '등록 다시 확인하기'는 같은 사진과 처음 고른 모드로 보낸다. 첫 요청이 저장됐다면 S3대로 그 아이를 받으므로, 고른 모드와 다른 모드의 아이로 홈에 가는 일이 없다

#888-S6 선택 상태에 따른 모드 단계 [테스트]
- Given 실제 계정이 `/pets/new`를 연다. 이 경로는 선택 상태와 상관없이 열린다(`isEmptyPetAllowedRoute`)
- Then  선택 상태가 `ready`·`unselected`(목록을 확인해 한 마리 이상, `requestedId` 없음)이면 모드 단계 없이 바로 등록하고, 요청 본문에 `mode`가 없어 `ACTIVE`로 등록된다
- Then  `empty`이면 S4처럼 모드 단계가 나온다. `error`·`forbidden`·`missing`처럼 마리 수를 확인하지 못했어도 모드 단계를 보인다
- Then  진입 확인이 끝나기 전(`entryPending`이거나 `loading`)에는 '다음'이 눌리지 않고 "함께하는 친구를 확인하고 있어요"가 보인다
- Then  진입 확인이 끝난 뒤의 상태로 한 번 정하고, 그 뒤 상태가 바뀌어도(등록 직후 `ready`가 되는 경우 포함) 단계를 바꾸지 않는다
- Given 0마리 계정의 계정 선택이 접근을 잃은 아이를 기억하고 있다(가족에서 빠진 경우 등)
- Then  진입 확인 중에 그 아이의 조회로 잠깐 `unselected`(`requestedId`가 그 아이)를 거친 뒤 목록 조회로 `empty`가 된다. 중간의 `unselected`로 정하지 않고 `empty`로 정해 모드 단계가 나온다
- `session-lost`는 지금처럼 로그인 복구 흐름이 맡는다

## 범위 밖

- 데모 계정의 `/welcome/register` 흐름과 `OnboardingScreen`은 바꾸지 않는다. 실제 계정의 `/welcome/register` → `/pets/new` 이동(#626)도 그대로다.
- 등록 뒤 모드 변경은 지금처럼 반려동물 관리의 모드 탭(#85)에서 한다.
- 가족 초대로 시작하는 흐름(`/family/join`)에는 모드 단계가 없다. 모드는 소유자가 정한다.

## 작업 순서

1. 등록 API가 `mode`를 받는다 — S1, S2, S3
   - 파일: `pet/adapter/in/web/CreatePetRequest.java`, `PetController.java`, `pet/application/port/in/CreatePetCommand.java`, `pet/domain/Pet.java`(지금 `Pet.create`는 `ACTIVE`로 고정이라 모드를 받는 생성 경로를 더함), `pet/application/service/CreatePetService.java`(사진을 잠그기 전에 모드를 정함. `PetModeParser.require`는 `null`을 거절하므로 생략·`null`은 parser를 부르기 전에 `ACTIVE`로 바꿈), `PetScenarioTest.java`
   - 확인: `./gradlew test --tests '*PetScenarioTest' --tests '*PetProfilePhotoScenarioTest'`
2. 첫 등록 화면에 모드 단계를 더한다 — S4, S5, S6
   - 파일: `features/pet/api/petManagementApi.ts`(`register`에 선택 `mode`), `features/pet/components/PetRegistration.tsx`, 새 `features/pet/components/PetStartModeStep.tsx`·`.module.css`, `features/pet/utils/petRegistrationSubmission.ts`(선택 상태로 모드 단계가 필요한지 정하는 함수, `unconfirmed`에서 처음 고른 모드 유지), `tests/pet-management-registration.test.ts`
   - 확인: `node --experimental-strip-types --test tests/pet-management-registration.test.ts tests/dependency-boundaries.test.ts`, `npx tsc --noEmit`, `npm run lint`
3. 로컬 서버에서 0마리 계정과 한 마리 이상 계정으로 S4~S6을 직접 확인하고, 데모 `/welcome/register`의 모드 단계와 나란히 캡처해 모양을 비교한다

## 정한 것

- 모드 단계는 첫 등록에만 보인다. 데모도 `/welcome`에서 시작한 첫 등록에서만 고르고, 아이를 추가할 때는 고르지 않는다. (2026-12-07 반려동물 담당 결정)
- 고른 모드는 등록 API가 받아 한 트랜잭션에 저장한다. 등록 뒤 `PATCH .../mode`를 따로 부르면 모드 변경만 실패했을 때 일상으로 남은 아이를 다시 고쳐야 한다. (2026-12-07 반려동물 담당 결정)
- "첫 등록"은 진입 경로가 아니라 서버 선택 상태로 판단한다. `status: "empty"`(소유·가족을 합쳐 0마리, #626-S2)는 첫 등록이고, 한 마리 이상이 확인된 `ready`·`unselected`만 추가 등록이다. `/welcome`에서 왔는지 주소로 넘기지 않아도 같은 계정을 가리키고, member의 `OnboardingScreen`을 고치지 않아도 된다.
- 판단 시점은 진입 확인(`entryPending`)이 끝난 때다. 계정이 기억한 아이에 접근할 수 없으면 선택 상태가 `unselected`를 먼저 내보낸 뒤 목록을 다시 읽어 `empty`가 되는데, 이 과정이 모두 진입 확인 안에서 일어난다. 처음 보인 상태로 정하면 0마리 계정이 추가 등록으로 분류된다. (PR #890 리뷰)
- 마리 수를 확인하지 못한 상태(`error`·`forbidden`·`missing`)에서도 모드 단계를 보인다. 0마리 계정이 모드를 고르지 못하고 일상으로 등록되는 것보다, 아이가 있는 계정에 단계가 하나 더 보이는 편이 되돌리기 쉽다. (PR #890 리뷰)
- 잘못된 `mode`는 이미 쓴 사진으로 보내도 400이다. 입력 오류를 사진 상태에 따라 200으로 넘기면 클라이언트 실수가 드러나지 않는다. (PR #890 리뷰)
- 모드 카드의 마크업과 스타일은 데모(`OnboardingScreen`의 모드 선택)와 같은 문구·배치·색으로 pet 컴포넌트에 옮긴다. member 파일(`OnboardingScreen.tsx`·`.module.css`)은 다른 담당 영역이라 고치거나 가져다 쓰지 않는다.
- 모드 선택 단계는 데모 첫 등록의 모드 화면과 똑같이 만든다. 브랜드, 수채화 배경, 제목·부제, 카드, 안내, 버튼의 문구·배치·색이 같고, 앱 헤더와 본문 여백 위를 덮어 화면 전체를 쓴다. 데모 아래의 체험 안내 줄만 없다. 데모에 없는 '아이 소개로 돌아가기'도 두지 않는다. (2026-12-08 반려동물 담당 결정, 고침 #897: 복귀 링크를 두기로 했던 가정을 바꿈)

## 가정

- 판단은 진입 확인이 끝난 뒤의 선택 상태로 한 번 한다(#888-S6). 모드 단계에 있는 동안 다른 기기에서 아이가 생겨도 단계는 그대로 두고, 등록 결과는 서버 기준을 따른다.
- 같은 사진으로 다시 보낸 등록은 지금처럼 처음 등록한 아이를 돌려준다. 다시 보낸 요청의 `mode`는 반영하지 않는다(#888-S3).

## 참고

- 등록 화면은 사진 asset을 먼저 준비한 뒤 `POST /pets`를 한 번 보내고, 실패 원인에 따라 같은 asset을 다시 쓴다(`registerPetWithPreparedPhoto`, #627). 모드는 이 요청 본문에 더하므로 재시도 규칙이 바뀌지 않는다.
- 등록 뒤 홈 이동은 `completeSetup`이 접근 확인과 선택 저장을 마친 뒤 `/home?petId=…`로 간다(#626-S4). 홈은 아이의 `mode`로 일상·정원 화면을 고른다.
