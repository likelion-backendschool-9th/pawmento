# 관리자는 엽서 회원당 하루 제한 없이 만들기

관련 이슈: [#993](https://github.com/likelion-backendschool-9th/pawmento/issues/993)

## 한눈에
- 끝나면: 관리자는 오늘 3장을 넘겨도 엽서를 만든다. 서비스 전체 하루 상한(기본 100장)은 관리자에게도 그대로 걸린다.
- 결정 필요: 없음
- 규모: 1단계 (백엔드만)

## 1. 관리자의 회원당 제한 해제 (#993-R1)
관리자의 회원당 하루 상한은 서비스 전체 하루 상한과 같다.

#993-S1 정상 [테스트]
- Given DB의 역할이 `ADMIN`인 회원 A가 오늘(Asia/Seoul) 엽서 3장을 요청했다
- When  A가 4번째를 요청한다
- Then  202를 받고, A의 오늘 회원당 횟수는 4다
- When  A가 `GET /api/v1/postcards/usage?petId=10`을 부른다
- Then  `{"beta": true, "dailyLimit": 100, "usedToday": 4, "remainingToday": 96}`을 받는다

#993-S2 역할을 잃으면 다시 제한 [테스트]
- Given A가 관리자일 때 오늘 4장을 요청한 뒤 DB의 역할이 `USER`로 바뀌었다
- When  A가 로그인을 새로 하지 않고 5번째를 요청한다
- Then  409와 `message: "엽서는 베타 기간에 하루 3장까지 만들 수 있어요."`를 받고 엽서 행이 늘지 않는다
- When  A가 같은 세션으로 `GET /api/v1/postcards/usage?petId=10`을 부른다
- Then  `{"beta": true, "dailyLimit": 3, "usedToday": 4, "remainingToday": 0}`을 받는다

## 2. 전체 상한 유지 (#993-R2)
서비스 전체 하루 상한은 역할과 상관없이 적용한다.

#993-S3 전체 상한 [테스트]
- Given 오늘 전체 생성 횟수가 100이다
- When  관리자 A가 요청한다
- Then  409와 `message: "오늘은 엽서를 더 만들 수 없어요. 내일 다시 시도해 주세요."`를 받고 엽서 행이 늘지 않는다

## 범위 밖
- 서비스 전체 하루 상한 해제
- 화면 변경. 우체통은 지금처럼 `remainingToday`를 그대로 보여 준다.
- 엽서의 다른 조건 해제. 관리자도 정원 모드인 본인 반려동물과 동의가 필요하다.

## 작업 순서
1. 요청과 남은 횟수 조회에 관리자 상한 적용 — #993-S1, S2, S3
   - 파일: `postcard/domain/PostcardPolicy.java`, `postcard/application/port/out`의 관리자 확인 포트, `postcard/adapter/out/member`의 어댑터, `RequestPostcardService.java`, `GetPostcardUsageService.java`, `PostcardScenarioTest.java`
   - 확인: `PostcardScenarioTest`와 ArchUnit 테스트

## 정한 것
- 서비스 전체 하루 상한은 유지한다. 키 유출이나 버그로 요청이 몰릴 때 비용을 막는 장치다.

## 가정
- 개발 서버와 운영에 똑같이 적용하고, 켜고 끄는 설정은 두지 않는다.
- 관리자인지는 토큰이 아니라 요청마다 DB의 지금 역할로 확인한다. 다른 관리자 기능과 같다.
- 관리자가 만든 엽서도 회원당 횟수와 전체 횟수에 센다. 실패하면 일반 회원처럼 회원당 횟수를 돌려준다.
- 관리자의 `remainingToday`는 전체 상한에서 본인 횟수만 뺀 값이다. 다른 회원이 쓴 만큼은 빠지지 않는다. 화면에는 전체 한도가 차면 만들 수 없다는 안내가 이미 있다.
