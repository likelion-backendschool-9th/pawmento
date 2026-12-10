<p align="center">
  <img src="docs/Frontend/brand/pawmento-logo.webp" width="320" alt="책 위에 모인 반려동물을 그린 PawMento 로고">
</p>

<h1 align="center">PawMento</h1>

<p align="center"><strong>함께하는 오늘부터, 오래도록 간직할 기억까지.</strong></p>

<p align="center">
  <a href="https://pawmento.newlecture.com">개발 서버</a> ·
  <a href="#화면으로-보는-pawmento">화면 둘러보기</a> ·
  <a href="#실행과-확인">로컬에서 실행</a>
</p>

산책하다 오래 멈춰 선 곳, 낮잠에서 깬 얼굴, 이름을 부를 때 들리던 발소리. PawMento는 반려동물과 함께한 평범한 하루를 사진과 목소리, 짧은 글로 남기는 서비스입니다. 스마트폰에서 바로 열 수 있고, 지원하는 브라우저에서는 홈 화면에 추가해 PWA로 사용할 수 있습니다.

<p align="center">
  <a href="https://github.com/likelion-backendschool-9th/pawmento/actions/workflows/ci.yml"><img src="https://github.com/likelion-backendschool-9th/pawmento/actions/workflows/ci.yml/badge.svg?branch=develop" alt="develop CI 상태"></a>
</p>

### 한눈에 보기

| 기간 | 팀 | 도메인 | API | 테스트 |
| --- | --- | --- | --- | --- |
| 2026.11 ~ 2026.12 | 5명 | 15개 | 146개 | 백엔드 약 1,190개 · 프론트엔드 약 780개 |

- **기록을 쉽게 시작하기** · 오늘의 질문 한 문장, 사진·음성 첨부, 산책 경로 자동 저장
- **함께 기록하기** · 초대 코드로 가족이 같은 반려동물을 함께 기록
- **내 속도로 다시 보기** · 이별 뒤에는 보호자가 고른 때에 기억의 정원으로 전환
- **믿고 맡기기** · 위치정보 동의와 철회, 사진 메타데이터 제거, 탈퇴 30일 복구

## 목차

1. [PawMento를 만든 이유](#pawmento를-만든-이유)
2. [화면으로 보는 PawMento](#화면으로-보는-pawmento)
3. [기술 스택과 코드 구조](#기술-스택과-코드-구조)
4. [기술적 고민과 결정](#기술적-고민과-결정)
5. [실행과 확인](#실행과-확인)
6. [배포와 협업](#배포와-협업)
7. [만든 사람들](#만든-사람들)

## PawMento를 만든 이유

<p align="center">
  <img src="docs/Frontend/brand/dogs-watercolor.webp" width="720" alt="서로 다른 세 마리의 강아지가 함께 달리는 수채화">
</p>

사진첩을 넘기다 보면 반려동물의 모습은 선명한데, 그날 어디에 갔는지, 왜 그렇게 웃었는지, 이름을 부르자 어떤 소리가 들렸는지는 점점 흐려집니다. 일기로 남기고 싶어도 빈 화면 앞에서 무슨 말부터 써야 할지 막막할 때가 있습니다. 팀은 이런 순간을 오래 간직하려면 **기록을 시작하는 일**과 **나중에 다시 찾아보는 일**이 모두 쉬워야 한다고 생각했습니다.

- **한 문장으로 시작하기** · 오늘의 질문에 짧게 답하거나 자유롭게 일기를 쓰고, 그날의 사진과 음성을 함께 남길 수 있게 했습니다.
- **장소에서 기억 찾기** · 달력에서 날짜를 고르거나, 추억 지도에서 단골 산책길과 일기에 표시한 장소를 따라 지난 기록을 찾아볼 수 있게 했습니다.
- **내 속도로 다시 보기** · 이별을 겪은 뒤에는 보호자가 준비됐을 때 기억의 정원을 직접 열 수 있도록 했습니다. 음성도 듣고 싶을 때 눌러 재생합니다.

팀은 이 출발점을 바탕으로 보호자의 기록 습관과 질문형 기록에 대한 반응을 알아보기 위한 첫 사용자 설문을 설계했습니다. [사용자 설문 설계](docs/research/user-survey.md), [질문 설계](docs/question/README.md), [지도 설계](docs/map/README.md)

초기 기획의 단계별 목표와 MVP 완료 기준은 [로드맵](docs/roadmap.md)에 정리했습니다.

## 화면으로 보는 PawMento

### 웹 · 데스크톱

<p align="center">
  <img src="docs/Frontend/screenshots/daily-desktop.png" width="760" alt="웹 메인 화면에 보리의 최근 사진과 오늘의 질문이 보인다">
</p>

### 앱 · 모바일 PWA

**함께하는 오늘** · **기억의 정원** · **추억 지도**

<p align="center">
  <a href="docs/Frontend/screenshots/daily-mobile.png"><img src="docs/Frontend/screenshots/daily-mobile-preview.png" width="30%" alt="모바일 앱의 함께하는 오늘 홈"></a>
  <a href="docs/Frontend/screenshots/garden-mobile.png"><img src="docs/Frontend/screenshots/garden-mobile-preview.png" width="30%" alt="모바일 앱의 기억의 정원 홈"></a>
  <a href="docs/Frontend/screenshots/map-mobile.png"><img src="docs/Frontend/screenshots/map-mobile.png" width="30%" alt="모바일 앱의 추억 지도와 하단 탐색 메뉴"></a>
</p>

### 최근 화면

**시작 공간 고르기** · **기억의 정원** · **추억 지도의 기억 핀** · **산책 결과**

<p align="center">
  <img src="frontend/tests/screenshots/auth-onboarding/mode-choice.png" width="23%" alt="첫 반려동물을 등록할 때 일상과 기억의 정원 중 시작 공간을 고르는 화면">
  <img src="frontend/tests/screenshots/mobile-design/garden-butterflies-mobile.png" width="23%" alt="밤하늘과 나비 아래 반려견이 앉아 있는 기억의 정원 홈">
  <img src="frontend/tests/screenshots/memory-map/pins.png" width="23%" alt="서울숲 주변 지도에 발자국 모양 기억 핀이 찍힌 추억 지도">
  <img src="frontend/tests/screenshots/walk-result/mobile.png" width="23%" alt="산책 경로와 이동 거리, 이동 시간을 보여 주는 산책 결과 창">
</p>

*개발 중 화면 검토용으로 찍은 데모 데이터 화면입니다.*

### 사용 흐름

```mermaid
flowchart LR
    A["가입<br/>이메일 인증 · 소셜"] --> B["반려동물 등록<br/>일상 · 정원 고르기"]
    B --> C["기록<br/>일기 · 오늘의 질문 · 산책"]
    C --> D["다시 보기<br/>달력 · 추억 지도 · 홈 요약"]
    B --> E["가족 초대<br/>소유주가 코드 발급"]
    E --> C
    C --> F["커뮤니티<br/>글 · 피드"]
    D --> G["기억의 정원<br/>무작위 기억 · 엽서"]
```

### 웹에서 둘러보는 주요 기능

#### 오늘의 질문에 답하고, 달력에서 다시 만나기

오늘의 질문 한 문장에 답하거나, 마음에 남은 일을 자유롭게 적습니다. 달력에서 날짜를 골라 그날의 일기를 다시 읽을 수 있습니다.

<p align="center">
  <img src="docs/Frontend/screenshots/questions-desktop.png" width="40%" alt="오늘의 질문과 이전 질문 답변을 보여 주는 화면">
  <img src="docs/Frontend/screenshots/diary-calendar-desktop.png" width="54.7%" alt="날짜를 골라 반려동물의 일기를 다시 보는 달력 화면">
</p>

<p align="center">
  <img src="docs/Frontend/gifs/question.gif" width="32%" alt="홈에서 오늘의 질문으로 들어가 답을 쓰고 이전 질문을 보는 모바일 화면">
  <img src="docs/Frontend/gifs/diary-calendar.gif" width="32%" alt="일기 목록에서 일기를 열고 달력에서 날짜를 골라 그날 기록을 보는 모바일 화면">
</p>

*모바일 화면 · 왼쪽부터 오늘의 질문, 일기와 달력*

#### 추억 지도와 산책 기록

<p align="center">
  <img src="docs/Frontend/screenshots/map-desktop.png" width="760" alt="보리의 추억 지도에 서울숲과 한강 주변의 기억 핀이 보이고, 산책 길 탭으로 전환할 수 있다">
</p>

*데스크톱의 추억 지도에 데모용 기억 핀을 표시한 화면입니다.*

- **추억 지도** · 일기에 장소를 직접 표시하거나, 위치 사용에 동의하면 사진에 담긴 위치(GPS)로 장소를 붙여 지도에 핀을 남깁니다. [사진 위치 연동 설계](docs/map/photo-location.md)
- **산책 기록** · 산책을 시작하고 끝내면 그사이 수집한 GPS 좌표를 경로로 저장합니다. 저장한 경로는 날짜별로 다시 볼 수 있습니다.
- **정보 지도** · 공공데이터에서 모은 동물병원·미용업소·동물보호센터를 지역별 묶음으로 보여 주고, 핀을 누르면 주소·전화번호와 출처를 봅니다. [정보 지도 설계](docs/map/animal-places.md)

<p align="center">
  <img src="docs/Frontend/gifs/walk.gif" width="32%" alt="실제로 걸으며 산책 경로와 거리가 쌓이고 마지막에 오늘의 산책 결과가 나오는 모바일 화면">
  <img src="docs/Frontend/gifs/places-map.gif" width="32%" alt="정보 지도에서 서울과 중구로 들어가 동물병원 핀을 눌러 주소와 전화번호를 보는 모바일 화면">
</p>

*모바일 화면 · 왼쪽부터 실제로 걸으며 녹화한 산책 기록(40배속), 정보 지도*

지도 화면은 `/pets/[petId]/map`에 있습니다. 로컬에서 네이버 지도 키를 설정하면 실제 지도를 볼 수 있고, 키가 없으면 예시 지도가 표시됩니다. [지도 기능과 로컬 설정](docs/map/README.md)

#### 기억의 정원에서, 한 장의 엽서로

보호자는 반려동물마다 **함께하는 오늘(ACTIVE)** 과 **기억의 정원(GARDEN)** 모드를 직접 선택합니다. 정원에서는 남겨 둔 기억을 다시 보고, 일기 한 편을 골라 기억 엽서를 만들 수 있습니다.

<p align="center">
  <img src="docs/Frontend/screenshots/garden-desktop.png" width="48.9%" alt="반려견 보리의 추억을 둘러보는 기억의 정원 화면">
  <img src="docs/Frontend/screenshots/postcard-scene-desktop.png" width="48%" alt="반려동물의 추억을 수채화풍 이미지로 담은 기억 엽서 화면">
</p>

<p align="center">
  <img src="docs/Frontend/gifs/memory-garden.gif" width="32%" alt="기억의 정원 안내를 지나 나비를 눌러 남겨 둔 기억 한 조각을 여는 모바일 화면">
  <img src="docs/Frontend/gifs/postcard.gif" width="32%" alt="우체통에서 엽서 보관함을 열고 엽서의 그림 앞면과 편지 뒷면을 보는 모바일 화면">
</p>

*모바일 화면 · 왼쪽부터 기억의 정원, 기억 엽서*

#### 가족이 함께 쓰는 기록

반려동물 한 마리를 여러 보호자가 함께 기록합니다. 소유주가 초대 코드를 만들면 10분 동안 여러 가족이 같은 코드로 들어올 수 있고, 들어온 가족은 일기와 질문 답변을 함께 쓰고 봅니다. 소유주는 가족 중 한 명에게 반려동물을 넘길 수 있고, 소유주가 탈퇴하면 가장 먼저 가족이 된 회원에게 넘어갑니다. 일기에 남긴 장소는 위치 공유에 동의한 가족에게만 보입니다. [가족](docs/family/README.md)

<p align="center">
  <img src="docs/Frontend/gifs/family-invite.gif" width="32%" alt="가족 화면에서 초대 코드와 남은 시간을 보고, 받은 사람이 코드로 참여하는 모바일 화면">
</p>

*모바일 화면 · 만든 초대 코드는 다시 열어도 남은 시간과 함께 보입니다*

#### 커뮤니티와 피드

반려동물이 있는 회원끼리 글과 사진, 댓글로 이야기를 나눕니다. 글에 좋아요와 북마크를 남기고, 불편한 글은 신고합니다. 작성자 이름(`닉네임#태그`)을 누르면 그 회원의 피드로 가서 쓴 글을 모아 보고, 내 피드에서는 내가 좋아요·북마크한 글도 다시 찾습니다. 탈퇴한 작성자의 글은 이름 대신 "탈퇴한 회원"으로 보입니다. [커뮤니티](docs/community/README.md), [피드](docs/mypage/feed.md)

<p align="center">
  <img src="docs/Frontend/gifs/community.gif" width="32%" alt="커뮤니티 글 목록에서 사진이 있는 글을 열어 보는 모바일 화면">
</p>

*모바일 화면 · 커뮤니티 글 목록과 글 상세*

#### 계정과 위치정보 보호

이메일 인증번호로 가입하고, Google·카카오 계정을 연결해 로그인할 수도 있습니다. 비밀번호를 잊으면 로그인 화면에서 인증번호로 다시 정합니다. 탈퇴하면 30일 동안 기다렸다가 지우고, 그사이 다시 로그인하면 복구할 수 있습니다. 산책·사진 위치·지도처럼 위치를 쓰는 기능은 위치정보 이용약관에 동의해야 열리고, 동의를 철회하면 그동안 쌓인 위치 기록을 파기합니다. [회원](docs/member/README.md), [탈퇴](docs/member/withdrawal.md), [위치정보 이용약관](docs/legal/location-terms.md)

#### 운영자 화면

관리자는 데스크톱 전용 화면에서 가입·첫 기록 같은 운영 현황을 보고, 회원을 조회해 기간 정지하고, 신고를 처리하거나 기각합니다. 오늘의 질문을 등록·수정하고, 문의하기로 들어온 문의와 위치정보 철회 요청에 답합니다. [관리자](docs/admin/README.md)

### 현재 구현 범위

아래 기능은 실제 계정에서 백엔드 API에 연결되어 동작합니다. 개발 서버에서 바로 써 볼 수 있습니다.

- **계정** · 이메일 인증번호로 가입하고, 로그인 화면에서 비밀번호를 다시 정할 수 있습니다. 소셜 계정을 연결·해제할 수 있고, 탈퇴한 뒤 30일 안에 다시 로그인하면 계정을 복구할 수 있습니다. [회원](docs/member/README.md)
- **반려동물과 가족** · 여러 반려동물을 등록·관리합니다. 소유주가 만든 초대 코드(10분 동안 여러 명이 사용)로 가족을 맞아 함께 기록하고, 반려동물을 가족에게 넘길 수 있습니다. [반려동물](docs/pet/README.md), [가족](docs/family/README.md)
- **기록** · 일기와 오늘의 질문 답변을 사진·음성과 함께 남기고, 목록과 달력에서 다시 봅니다. 홈에서는 최근 기록을 모아 보여 줍니다. [다이어리](docs/diary/README.md), [질문](docs/question/README.md)
- **지도** · 일기에 남긴 장소를 추억 지도의 핀으로 보고, 산책을 시작해 경로를 저장한 뒤 날짜별로 다시 봅니다. 정보 지도(`/places`)에서는 공공데이터에서 수집한 동물병원·미용업소·동물보호센터를 찾습니다. [지도](docs/map/README.md), [정보 지도 설계](docs/map/animal-places.md)
- **기억의 정원과 엽서** · 정원에서는 남겨 둔 기억을 무작위로 다시 만나고, 일기를 골라 AI(Gemini)로 기억 엽서를 만들어 우체통에 보관하고 내려받습니다. [정원](docs/garden/README.md), [엽서 생성 설계](docs/postcard/generate.md)
- **커뮤니티와 피드** · 반려동물이 있는 회원은 글·댓글·사진을 올리고 좋아요·북마크·신고를 할 수 있습니다. 작성자를 누르면 그 회원의 피드에서 글을 모아 봅니다. [커뮤니티](docs/community/README.md), [피드](docs/mypage/feed.md)
- **운영** · 관리자 화면에서 운영 현황, 회원 조회와 정지, 신고 처리, 질문, 문의 답변, 공지사항을 관리합니다. 위치정보 동의와 철회, 확인자료 보관도 처리합니다. [관리자](docs/admin/README.md), [공지사항](docs/notice/notice.md), [위치정보 이용약관](docs/legal/location-terms.md)

타임라인과 미디어 모아 보기는 실제 계정에서 아직 준비 중이고, 데모 계정에서 목업으로 볼 수 있습니다. [앱 데모 문서](docs/app-demo/README.md)

## 기술 스택과 코드 구조

**프론트엔드**

![Next.js 16](https://img.shields.io/badge/Next.js%2016-000000?style=flat-square&logo=nextdotjs&logoColor=white)
![React 19](https://img.shields.io/badge/React%2019-61DAFB?style=flat-square&logo=react&logoColor=black)
![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?style=flat-square&logo=typescript&logoColor=white)
![PWA](https://img.shields.io/badge/PWA-5A0FC8?style=flat-square&logo=pwa&logoColor=white)

**백엔드**

![Java 21](https://img.shields.io/badge/Java%2021-ED8B00?style=flat-square)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot%204-6DB33F?style=flat-square&logo=springboot&logoColor=black)
![Spring Security](https://img.shields.io/badge/Spring%20Security-6DB33F?style=flat-square&logo=springsecurity&logoColor=black)
![Spring Data JPA](https://img.shields.io/badge/Spring%20Data%20JPA-6DB33F?style=flat-square&logo=spring&logoColor=black)

**데이터와 파일**

![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![FFmpeg](https://img.shields.io/badge/FFmpeg-007808?style=flat-square&logo=ffmpeg&logoColor=white)

**실행과 배포**

![Docker Compose](https://img.shields.io/badge/Docker%20Compose-2496ED?style=flat-square&logo=docker&logoColor=black)
![nginx](https://img.shields.io/badge/nginx-009639?style=flat-square&logo=nginx&logoColor=black)
![GitHub Actions](https://img.shields.io/badge/GitHub%20Actions-2088FF?style=flat-square&logo=githubactions&logoColor=black)
![GHCR](https://img.shields.io/badge/GHCR-181717?style=flat-square&logo=github&logoColor=white)

**테스트**

![JUnit 5](https://img.shields.io/badge/JUnit%205-25A162?style=flat-square&logo=junit5&logoColor=white)
![Testcontainers](https://img.shields.io/badge/Testcontainers-291A3F?style=flat-square)
![ArchUnit](https://img.shields.io/badge/ArchUnit-555555?style=flat-square)
![node:test](https://img.shields.io/badge/node%3Atest-339933?style=flat-square&logo=nodedotjs&logoColor=white)

미디어 파일은 파일시스템에 저장하고, 올릴 때 FFmpeg로 사진·음성 형식을 검사합니다.

**함께 쓰는 외부 서비스**

| 서비스 | 쓰는 곳 | 키가 없을 때 |
| --- | --- | --- |
| 네이버 지도 | 추억 지도·산책·정보 지도 화면, 장소 이름과 주소 확인 | 예시 지도로 보입니다 |
| 공공데이터포털 | 동물병원·미용업소·동물보호센터 수집 | 장소를 새로 수집하지 못합니다 |
| Google Gemini | 기억 엽서 그림 생성 | 로컬 기본 설정은 외부 호출 없이 생성 흐름을 확인합니다 |
| Google·카카오 로그인 | 소셜 로그인과 계정 연결 | 그 제공자만 막히고 이메일 로그인은 됩니다 |
| SMTP 메일(Gmail) | 가입·비밀번호 찾기 인증번호, 정지 안내 메일 | 인증번호 메일을 보내지 못합니다 |

### 시스템 구성

```mermaid
flowchart LR
    User["브라우저 · PWA"] --> Nginx["nginx<br/>웹·API 분기"]
    Nginx -->|"웹 요청"| Front["Next.js<br/>화면"]
    Nginx -->|"/api/"| Back["Spring Boot<br/>REST API"]
    Back --> DB[("PostgreSQL")]
    Back --> Files[("파일 저장소<br/>사진 · 음성")]
    Back -.-> Naver["네이버 지도<br/>주소 확인"]
    Back -.-> Public["공공데이터포털<br/>장소 수집"]
    Back -.-> Gemini["Google Gemini<br/>엽서 그림"]
    Back -.-> OAuth["Google · 카카오<br/>로그인"]
    Back -.-> Mail["SMTP<br/>인증 메일"]
```

브라우저는 쿠키(HttpOnly)에 담긴 토큰으로 API를 부릅니다. 점선은 키가 있을 때만 쓰는 외부 서비스입니다. 개발 서버는 GitHub Actions가 만든 이미지를 Docker Compose로 띄웁니다.

### 코드 구조

```text
pawmento/
├── frontend/
│   ├── app/          페이지, 레이아웃, 의존성 조립
│   ├── features/     반려동물·일기·질문·지도 등 기능별 UI와 API 연결
│   ├── components/   공용 UI
│   └── mocks/        데모 데이터와 브라우저 목업
├── backend/
│   └── src/main/java/com/pawmento/
│       ├── global/   공통 보안, 예외 처리, 웹 설정
│       └── <도메인>/  도메인마다 domain · application · adapter
├── nginx/            웹·API 요청 분기
├── docs/             도메인별 요구사항과 설계 결정
└── compose.yaml      전체 서비스 구성
```

백엔드와 프론트엔드, 문서는 같은 도메인 이름을 씁니다.

| 도메인 | 맡는 일 |
| --- | --- |
| `member` | 가입·로그인·인증번호 메일, 소셜 계정, 약관·위치정보 동의, 탈퇴와 복구 |
| `pet` | 반려동물 등록·관리, 함께하는 오늘·기억의 정원 모드, 마지막 선택 |
| `family` | 초대 코드, 가족 들어오기·나가기, 소유주 넘기기 |
| `diary` | 일기 작성·조회, 사진 위치와 가족 위치 공유 |
| `question` | 오늘의 질문 배정과 답변 |
| `media` | 사진·음성 업로드, 형식 검사, 보관과 정리 |
| `map` | 추억 지도 핀, 산책 경로, 정보 지도 장소 수집 |
| `garden` | 정원 홈, 무작위 기억 |
| `postcard` | 기억 엽서 생성·보관·내려받기 |
| `community` | 글·댓글·사진, 좋아요·북마크 |
| `mypage` | 내 피드와 작성자 피드 (프론트엔드·문서) |
| `report` | 게시글 신고 접수와 신고 당시 기록 |
| `inquiry` | 문의하기, 위치정보 철회 요청 |
| `admin` | 운영 현황, 회원 조회·정지, 신고·질문·문의 관리 |
| `notice` | 관리자의 공지사항 쓰기·고치기·지우기, 회원의 공지 목록 |

[문서 안내](docs/README.md), [백엔드 구조 규칙](docs/backend-architecture.md), [프론트엔드 구조](docs/frontend-structure/README.md)

### 헥사고날 아키텍처 · 일기 작성 예시

```mermaid
flowchart LR
    HTTP["POST /api/v1/diaries"] --> Web["DiaryController"]
    Web --> In["CreateDiaryEntryUseCase"]

    subgraph Core["일기 도메인의 핵심"]
        In --> Service["CreateDiaryEntryService"]
        Service --> Tx["CreateDiaryEntryTransaction"]
        Tx --> Domain["DiaryEntry"]
        Tx --> Out["SaveDiaryEntryPort"]
    end

    Out --> Storage["DiaryEntryPersistenceAdapter"]
    Storage --> DB[("PostgreSQL")]
```

화살표는 실행 흐름입니다. 컨트롤러는 입력 포트를 호출하고, 생성 트랜잭션은 도메인 객체를 만든 뒤 출력 포트로 저장을 요청합니다. 코드 의존성은 저장 어댑터에서 출력 포트 쪽을 향합니다. 포트는 `application/port/`, 업무 규칙은 `domain/`, HTTP와 저장소 구현은 `adapter/`에 둡니다. [백엔드 구조](docs/backend-architecture.md)

### 핵심 ERD · 반려동물과 기록

반려동물을 중심으로 일기, 첨부, 지도 핀, 산책, 가족 관계를 보여 줍니다. 선은 코드에서 사용하는 ID 관계와 개수를 나타냅니다.

```mermaid
erDiagram
    member ||--o{ pets : "소유"
    member ||--o{ pet_family_members : "가입"
    pets ||--o{ pet_family_members : "가족 구성원"
    pets ||--o{ diary_entries : "일기"
    pets ||--o{ media_assets : "미디어"
    diary_entries ||--o{ diary_attachments : "첨부"
    media_assets ||--o{ diary_attachments : "참조"
    diary_entries ||--o| diary_location : "지도 핀"
    pets ||--o{ diary_location : "위치 기록"
    pets ||--o{ walks : "산책"
    walks ||--o{ walk_points : "경로 좌표"

    member {
        bigint id PK
    }
    pets {
        bigint id PK
        bigint owner_member_id
        string mode
    }
    pet_family_members {
        bigint id PK
        bigint pet_id
        bigint member_id
    }
    diary_entries {
        bigint id PK
        bigint pet_id
    }
    media_assets {
        bigint id PK
        bigint pet_id
    }
    diary_attachments {
        bigint diary_id PK
        bigint asset_id PK
    }
    diary_location {
        bigint id PK
        bigint diary_id UK
        bigint pet_id
        double latitude
        double longitude
    }
    walks {
        bigint id PK
        bigint pet_id
    }
    walk_points {
        bigint id PK
        bigint walk_id
    }
```

[반려동물](docs/pet/README.md), [다이어리](docs/diary/README.md), [미디어](docs/media/README.md), [가족](docs/family/README.md), [지도](docs/map/README.md)

### 핵심 ERD · 커뮤니티와 운영

회원이 쓰는 글과 반응, 신고·문의를 보여 줍니다.

```mermaid
erDiagram
    member ||--o{ posts : "작성"
    post_categories ||--o{ posts : "분류"
    posts ||--o{ post_attachment : "사진"
    posts ||--o{ comments : "댓글"
    member ||--o{ comments : "작성"
    posts ||--o{ post_likes : "좋아요"
    posts ||--o{ post_bookmarks : "북마크"
    member ||--o{ reports : "신고"
    posts ||--o{ reports : "신고 대상"
    reports ||--o{ report_snapshot_attachment : "신고 당시 사진"
    member ||--o{ inquiry : "문의"
    member ||--o{ member_suspension : "정지"
    member {
        bigint id PK
        string nickname
        string tag
    }
    posts {
        bigint id PK
        bigint author_id
        bigint category_id
    }
    comments {
        bigint id PK
        bigint post_id
        bigint author_id
    }
    reports {
        bigint id PK
        bigint target_id
        bigint reporter_id
    }
    inquiry {
        bigint id PK
        bigint member_id
    }
```

[커뮤니티](docs/community/README.md), [신고](docs/report/README.md), [관리자](docs/admin/README.md)

## 기술적 고민과 결정

기능을 만들며 부딪힌 문제와, 팀이 고른 방법과 그 이유입니다. 자세한 시나리오와 테스트는 링크한 문서에 있습니다.

| 주제 | 문제 | 결정 |
| --- | --- | --- |
| 초대 코드 | 코드가 DB에서 새면 누구나 가족이 될 수 있다. 화면을 나갔다 들어오면 코드가 계속 늘었다 | 코드는 HMAC 해시로만 저장한다. 10분 동안 여러 명이 쓰고, **소유주만** 만들며 반려동물마다 살아 있는 코드는 1개다. 만든 코드는 브라우저가 기억하고 서버에 남은 시간을 다시 확인한다 ([가족](docs/family/membership.md), #133 #1046 #1079) |
| 로그인 유지 | 다이어리를 쓰는 중 1시간이 지나면 401이 나 쓰던 글이 사라졌다 | refresh 토큰 대신, 발급 5분이 지난 토큰으로 요청하면 새 1시간 토큰으로 바꾸는 **슬라이딩 만료**를 쓴다. 관리자 토큰은 권한 회수가 늦어지지 않게 연장하지 않는다 ([인증](docs/member/auth-base.md), #898) |
| 위치정보 | 산책·사진 위치·가족 공유가 각자 위치를 다루면 동의 철회를 빠짐없이 처리하기 어렵다 | 위치를 쓰는 모든 기능이 **회원 단위 위치 동의 게이트**를 거친다. 쓴 기록은 좌표 없이 6개월 남기고, 철회하면 산책·사진 위치·핀을 한 작업으로 파기한다 ([위치 확인자료](docs/member/location-usage-record.md), #510 #774 #775) |
| 사진·음성 | 확장자만 믿으면 잘못된 파일이나 위치가 담긴 원본이 그대로 퍼진다 | FFmpeg·ffprobe로 실제 형식과 코덱을 검사하고, EXIF를 지운 서비스본과 썸네일만 내준다. 검사는 자원 제한(prlimit) 안에서 돌린다 ([미디어](docs/media/README.md), #33) |
| 탈퇴 | 실수로 탈퇴하면 가족과 함께 쌓은 기록이 함께 사라진다 | 30일 동안 기다렸다가 지우고, 그사이 로그인하면 복구한다. 가족이 있는 반려동물은 가장 먼저 가족이 된 회원에게 바로 넘긴다 ([탈퇴](docs/member/withdrawal.md), #155 #701) |
| 동시성 | 가입·내보내기·삭제·소유주 이전이 동시에 오면 가족 관계가 꼬일 수 있다 | 가족 상태를 바꾸는 요청은 모두 **반려동물 행을 먼저 잠그고** 권한을 확인한다. 경합 시나리오는 실제 PostgreSQL에서 테스트한다 (#133-S18) |
| 이메일 | `ss@q`처럼 받을 수 없는 주소로 가입이 진행됐고, 국제화 도메인은 메일이 다른 주소로 갈 수 있었다 | 가입·비밀번호 찾기에서 형식을 엄격히 보고, 보낼 때는 안전한 영문 주소로 바꿀 수 있을 때만 보낸다. 로그인은 기존 회원을 막지 않게 예전 검사를 둔다 ([이메일 인증](docs/member/email-verification.md), #1043) |
| 구조와 품질 | 5명이 동시에 15개 도메인을 고치면 의존이 엉키고 테스트가 끝없이 늘어난다 | 헥사고날 구조의 의존 방향을 테스트로 막고, 시나리오마다 테스트 수 상한(테스트 예산)을 CI가 확인한다 ([백엔드 구조 규칙](docs/backend-architecture.md), [테스트 기준](docs/testing.md)) |

## 실행과 확인

### Docker로 전체 실행

Docker를 켜고 저장소 루트에서 실행합니다.

```sh
docker compose up --build
```

브라우저에서 [localhost:8000](http://localhost:8000)을 엽니다. nginx가 웹 요청은 프론트엔드로, `/api/` 요청은 백엔드로 전달합니다. 종료할 때는 같은 위치에서 `docker compose down`을 실행합니다.

### 개발 서버 따로 실행

Java 21, Node.js 24, Docker가 필요합니다. 백엔드와 프론트엔드는 별도 터미널에서 실행합니다.

백엔드는 `backend/`에서 실행합니다. Spring Boot가 이 폴더의 `compose.yaml`로 PostgreSQL을 띄웁니다. IDE에서도 작업 디렉터리를 `backend/`로 지정합니다.

```sh
cd backend
./gradlew bootRun
```

프론트엔드는 저장소 루트에서 다음 명령으로 실행합니다.

```sh
cd frontend
npm ci
npm run dev
```

웹은 [localhost:3000](http://localhost:3000), 백엔드는 [localhost:8080](http://localhost:8080)에서 동작합니다. 프론트엔드 개발 서버가 `/api/` 요청을 백엔드로 전달합니다. 백엔드를 종료한 뒤 개발 DB도 끄려면 `backend/`에서 `docker compose down`을 실행합니다.

사진·음성 처리를 직접 확인하려면 `ffmpeg`, `ffprobe`, `prlimit`가 필요합니다. 전체 실행용 Docker 이미지에는 이 도구가 포함되어 있습니다. [미디어 실행 환경](docs/media/runtime.md)

### 환경 변수

키가 없어도 실행됩니다. 키가 필요한 기능만 꺼지거나 예시로 보입니다. Docker로 실행할 때는 저장소 루트의 `.env`에, 서버에서는 `.env.prod.example`을 보고 값을 채웁니다.

| 변수 | 쓰는 곳 |
| --- | --- |
| `NAVER_MAP_CLIENT_ID`, `NAVER_MAP_CLIENT_SECRET` | 네이버 지도와 주소 확인. Docker로 실행하면 `NAVER_MAP_CLIENT_ID`가 프론트엔드 빌드 인자 `NEXT_PUBLIC_NAVER_MAP_CLIENT_ID`로도 넘어갑니다 (`compose.override.yaml`) |
| `NEXT_PUBLIC_NAVER_MAP_CLIENT_ID` | `npm run dev`로 프론트엔드를 따로 실행할 때 `frontend/.env.local`에 넣는 지도 Client ID. 루트 `.env`에 넣어도 쓰이지 않습니다 ([지도](docs/map/README.md)) |
| `PUBLIC_DATA_SERVICE_KEY` | 정보 지도 장소 수집 |
| `GEMINI_API_KEY` | 기억 엽서 그림 생성 |
| `GOOGLE_CLIENT_ID`, `KAKAO_CLIENT_ID` 등 | 소셜 로그인 ([소셜 로그인](docs/member/social-login.md)) |
| `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | 인증번호 메일. 비우면 메일을 보내지 못합니다. 메일 서버(`SPRING_MAIL_HOST`)를 비우면 `smtp.gmail.com`을 씁니다 |

약관 동의 확인, 탈퇴 회원 정리, 위치정보 동의 확인 같은 운영 스위치는 `compose.yaml`의 주석에 켜기 전 확인할 문서가 적혀 있습니다.

### 검사 명령

| 실행 위치 | 명령 | 확인 범위 |
| --- | --- | --- |
| `backend/` | `./gradlew test` | 백엔드 테스트. Testcontainers가 테스트용 PostgreSQL을 띄웁니다. |
| `backend/` | `./gradlew test --tests '*HexagonalArchitectureTest'` | 도메인 사이와 계층 사이의 의존 방향 검사 |
| `frontend/` | `npm run lint` | ESLint 검사 |
| `frontend/` | `npm test` | 프론트엔드 테스트 |
| `frontend/` | `npm run build` | 프론트엔드 빌드 |

변경 범위에 맞는 로컬 검사와 백엔드 미디어 테스트의 추가 도구는 저장소 문서를 참고합니다. [검증 기준](docs/testing.md), [미디어 실행 환경](docs/media/runtime.md)

## 배포와 협업

`develop`에 머지하면 GitHub Actions가 검사와 이미지 빌드를 거쳐 이미지를 GHCR에 올리고 공용 개발 서버에 배포합니다. 운영 서버 배포는 계획 단계입니다. [개발 서버](https://pawmento.newlecture.com), [배포와 DB 구성](docs/deploy.md)

| GitHub Actions | 하는 일 |
| --- | --- |
| CI · Frontend lint·build | ESLint, 프론트엔드 테스트, 빌드 |
| CI · Backend test | 백엔드 전체 테스트(Testcontainers PostgreSQL, 미디어 도구 포함) |
| CI · Workflow scripts test | `.github/scripts`의 워크플로 스크립트 테스트 |
| CI · Test budget | 시나리오별 테스트 수가 기준을 넘지 않는지 확인 ([테스트 기준](docs/testing.md)) |
| CI · Image build · 배포 | 이미지를 만들어 GHCR에 올리고, `develop`이면 개발 서버에 배포 |
| PR path labels · Issue·PR meta | 바뀐 경로로 `frontend`·`backend` 라벨, 제목 머리말(`Feat:`·`Fix:`)로 종류 라벨을 붙이고 작성자를 담당자로 지정 |
| Notion todo sync | 이슈와 PR 상태를 팀 Notion 할 일과 맞춤 |
| Notify Campfire | `develop`·`main` 머지와 `hotfix` push를 팀 Campfire에 알림 |

- **Compose 설정** · 루트의 `compose.yaml`은 공통 서비스를 정의합니다. 로컬에서는 `compose.override.yaml`이 자동으로 적용되고, 서버에서는 `compose.prod.yaml`을 명시해 GHCR 이미지를 실행합니다. [Compose 파일과 서버 설정](docs/deploy.md#docker-compose-파일)
- **기능 변경** · 이슈를 만들고 해당 도메인의 계획 문서에서 요구사항과 시나리오를 검토합니다. [협업 규칙](CONTRIBUTING.md)
- **서비스 원칙** · 기억을 다시 볼 시점과 방식은 보호자가 고릅니다. 음성은 사용자가 재생하고, AI 생성 이미지는 원본 기록과 구분합니다. [서비스 원칙 전문](docs/service-principles.md)

## 만든 사람들

<div align="center">
<table align="center">
  <tr>
    <td align="center" valign="top">
      <a href="https://github.com/LuvZian"><img src="https://github.com/LuvZian.png?size=128" width="64" height="64" alt="김선아 GitHub 프로필 사진"></a><br>
      <a href="https://github.com/LuvZian"><strong>김선아</strong></a><br>
      <sub>@LuvZian<br>👑 팀 리더</sub><br><br>
      <strong>일기와 질문</strong><br>
      <sub>일기·질문 기록과 첨부<br>홈 요약·정원 나비 기억<br>사진 위치·가족 위치 공유</sub><br><br>
      <a href="https://github.com/likelion-backendschool-9th/pawmento/pulls?q=is%3Apr+author%3ALuvZian">PR 보기 ↗</a>
    </td>
    <td align="center" valign="top">
      <a href="https://github.com/jangabc3"><img src="https://github.com/jangabc3.png?size=128" width="64" height="64" alt="장준영 GitHub 프로필 사진"></a><br>
      <a href="https://github.com/jangabc3"><strong>장준영</strong></a><br>
      <sub>@jangabc3</sub><br><br>
      <strong>정보 지도와 산책</strong><br>
      <sub>정보 지도 장소 조회·지역 탐색<br>산책 GPS 경로와 기록<br>공공데이터 수집</sub><br><br>
      <a href="https://github.com/likelion-backendschool-9th/pawmento/pulls?q=is%3Apr+author%3Ajangabc3">PR 보기 ↗</a>
    </td>
    <td align="center" valign="top">
      <a href="https://github.com/lakesole"><img src="https://github.com/lakesole.png?size=128" width="64" height="64" alt="곽다윗 GitHub 프로필 사진"></a><br>
      <a href="https://github.com/lakesole"><strong>곽다윗</strong></a><br>
      <sub>@lakesole</sub><br><br>
      <strong>회원과 가족</strong><br>
      <sub>가입·인증 메일·탈퇴와 복구<br>소셜 계정·약관과 위치정보 동의<br>가족 초대·작성자 피드</sub><br><br>
      <a href="https://github.com/likelion-backendschool-9th/pawmento/pulls?q=is%3Apr+author%3Alakesole">PR 보기 ↗</a>
    </td>
    <td align="center" valign="top">
      <a href="https://github.com/D-Gyun103"><img src="https://github.com/D-Gyun103.png?size=128" width="64" height="64" alt="김도균 GitHub 프로필 사진"></a><br>
      <a href="https://github.com/D-Gyun103"><strong>김도균</strong></a><br>
      <sub>@D-Gyun103</sub><br><br>
      <strong>반려동물과 관리자</strong><br>
      <sub>반려동물 등록·관리·소유주 이전<br>관리자 운영 현황·회원·신고<br>질문 관리·문의하기</sub><br><br>
      <a href="https://github.com/likelion-backendschool-9th/pawmento/pulls?q=is%3Apr+author%3AD-Gyun103">PR 보기 ↗</a>
    </td>
    <td align="center" valign="top">
      <a href="https://github.com/isle-blu"><img src="https://github.com/isle-blu.png?size=128" width="64" height="64" alt="양덕관 GitHub 프로필 사진"></a><br>
      <a href="https://github.com/isle-blu"><strong>양덕관</strong></a><br>
      <sub>@isle-blu</sub><br><br>
      <strong>커뮤니티와 엽서</strong><br>
      <sub>글·댓글·좋아요·북마크<br>신고와 글 숨김<br>AI 엽서와 프론트엔드 구조</sub><br><br>
      <a href="https://github.com/likelion-backendschool-9th/pawmento/pulls?q=is%3Apr+author%3Aisle-blu">PR 보기 ↗</a>
    </td>
  </tr>
</table>
</div>
