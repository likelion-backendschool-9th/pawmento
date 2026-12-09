# media

사진·음성 파일 업로드에서 여러 이슈에 걸쳐 정한 것, 다른 도메인이 media를 쓰는 방법, 아직 정하지 않은 것을 모은다. 실행 방법과 도구 설정은 [실행 문서](runtime.md)에 있다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#30](https://github.com/likelion-backendschool-9th/pawmento/issues/30) | 다이어리·질문·미디어 설계 문서 작업 | [업로드 설계](upload.md) |
| [#33](https://github.com/likelion-backendschool-9th/pawmento/issues/33) | 사진·음성 녹음 공통 파일 업로드 | [업로드 설계](upload.md), [실행 문서](runtime.md) |
| [#47](https://github.com/likelion-backendschool-9th/pawmento/issues/47) | 미디어 볼륨·권한·백업 배포 결정 | [업로드 설계의 저장 방식](upload.md#저장-방식), [배포](../deploy.md) |
| [#79](https://github.com/likelion-backendschool-9th/pawmento/issues/79) | 필수 `petId` 쿼리를 헤더·본문으로 대신하지 못하게 하기 | [필수 쿼리 회귀 확인](upload.md#필수-쿼리-회귀-확인-79) |
| [#268](https://github.com/likelion-backendschool-9th/pawmento/issues/268) | 5분 음성 변환 안정화 | [음성 변환 계획](audio-validation.md) |
| [#335](https://github.com/likelion-backendschool-9th/pawmento/issues/335) | 사진 GPS 기반 다이어리 자동 위치와 동의 철회 | [사진 위치 연동](../map/photo-location.md) |
| [#361](https://github.com/likelion-backendschool-9th/pawmento/issues/361) | 커뮤니티 글 사진(`petId` 없는 업로드) | [내 피드](../mypage/feed.md) |
| [#605](https://github.com/likelion-backendschool-9th/pawmento/issues/605) | 커뮤니티 글쓰기 사진 첨부 화면 | [글 사진 화면](../community/post-photo-screen.md) |
| [#627](https://github.com/likelion-backendschool-9th/pawmento/issues/627) | 반려동물 등록 전 프로필 사진 업로드 | [프로필 사진](../pet/profile-photo.md#627-프로필-사진-필수-등록-및-유지) |
| [#678](https://github.com/likelion-backendschool-9th/pawmento/issues/678) | 사진 위치를 회원 위치 동의로 판단 | [사진 위치 자동 연결](../diary/photo-location-auto.md) |
| [#834](https://github.com/likelion-backendschool-9th/pawmento/issues/834) | 미디어 첨부 참조 수 자동 보정 | [자동 보정 계획](reference-reconciliation.md) |
| [#893](https://github.com/likelion-backendschool-9th/pawmento/issues/893) | MPF JPEG 정지 사진의 제한적 허용과 GPS 원본 보존 | [MPF JPEG 계획](jpeg-mpf.md) |

## 다른 도메인이 쓰는 방법

media는 파일 상태·검증·저장·조회 경로를 맡는다. 본문·작성자·첨부 순서·부모 글 권한은 쓰는 도메인(diary, question, pet, community)이 맡는다. (#33)

1. 화면이 `POST /media/uploads`로 세션을 만들고 `POST /media/{assetId}/content`로 파일 한 개를 보낸다.
2. `GET /media/{assetId}`로 READY가 된 것을 확인한 뒤 부모 글 저장 요청에 `attachmentIds`로 보낸다.
3. 부모 도메인은 media 입력 포트로 참조를 얻고 놓는다. 부모 글·첨부 행·참조 수는 같은 DB 트랜잭션에 저장한다. 파일 I/O는 이 트랜잭션 밖이다.
4. 가족이 보는 파일은 부모 도메인의 첨부 content API가 현재 읽기 권한을 확인한 뒤 media 포트로 내려준다.

경로·응답·오류 코드는 [업로드 설계의 API 계약](upload.md#api-계약-제안)에 있다.

## 정한 것

- 저장소는 Docker named volume이다. 백엔드 컨테이너의 `/var/lib/pawmento/media`에 일반 `media-data` 볼륨을 붙이고, 공개 정적 경로로 노출하지 않는다. S3·presigned URL은 쓰지 않는다. (#33, #47)
- 개발 서버는 지금 백업하지 않는다. 외부 테스터를 받기 전에 DB와 볼륨을 함께 백업·복구하는 절차를 만든다. (#47)
- 사진(JPEG·PNG·WebP)과 음성(WebM/Opus·Ogg/Opus·M4A·MP3)만 받는다. 영상은 신고 MIME과 실제 영상 트랙 둘 다 보고 거부한다. (#33)
- 파일당 15MiB(15,728,640바이트), 한 요청에 파일 하나, Spring 요청 16MiB, 이미지 4천만 픽셀, 음성 5분이다. 글 하나에 첨부 5개·합계 75MiB까지다. (#33, #47)
- 검증은 FFmpeg·ffprobe로 실제 형식·트랙·코덱을 보고, 이미지는 EXIF를 지운 서비스본과 512px 썸네일을, 음성은 메타데이터 없는 M4A/AAC 모노 서비스본을 만든다. 원본은 내주지 않는다. ([실행 문서](runtime.md), #33, #268)
- 음성 서비스본 변환은 CPU 45초·경과 60초의 별도 예산을 쓴다. 137·152 신호 종료는 형식 오류가 아니라 재시도할 장애로 본다. ([음성 변환 계획](audio-validation.md), #268)
- 상태는 `PENDING → UPLOADING → PROCESSING → READY`, 실패는 `REJECTED`, 정리는 `DELETING → DELETED`다. READY는 글에 연결됐다는 뜻이 아니며, 연결 여부는 `reference_count`와 도메인별 첨부 테이블로 본다. (#33)
- 업로드 세션은 10분, 글에 연결되지 않은 READY 파일은 24시간 뒤 정리한다. 한 회원이 열어 둘 수 있는 업로드는 5개다(올리는 중·검증 중·정리 중이거나 임시 파일이 남은 것). 넘으면 새 세션을 409로 거부한다. (`MediaPolicy`, #33)
- 업로드 요청에는 `X-Pawmento-Upload: 1`과 같은 출처가 필요하다. 인증·헤더 검사는 multipart 본문 파싱 전에 한다. (#33)
- `petId`는 URL 쿼리에서만 받고 공통 파서로 검사한다. 헤더·JSON·multipart 필드로 대신할 수 없다. (#79) 쿼리 해석의 공통화는 [#141](https://github.com/likelion-backendschool-9th/pawmento/issues/141)의 정한 것을 따른다.
- 용도는 `DIARY_ATTACHMENT`, `QUESTION_ANSWER_ATTACHMENT`, `PET_PROFILE`, `COMMUNITY_POST_ATTACHMENT`, `MEMBER_PROFILE` 다섯이다. 커뮤니티 사진과 피드 프로필 사진(`MEMBER_PROFILE`)은 `petId` 없이 업로더만 확인한다. (#361) (고침 #1096: 피드 프로필 사진 용도 추가) 등록 전 `PET_PROFILE`은 `petId` 없이 올리고, 반려동물 등록 트랜잭션에서 `pet_id`를 한 번 채운다. (#627) `petId`가 없는 자산의 응답 경로에는 `petId` 쿼리를 붙이지 않는다. (#605)
- GPS는 다이어리 사진에서만, 회원이 위치정보에 동의했을 때만 EXIF를 지우기 전에 뽑아 비공개 `media_asset_location`에 둔다. 동의 여부는 세션을 만들 때 서버가 회원 위치 동의로 정하고, 업로드 요청의 사진별 동의 필드(`locationConsent`)는 400으로 거부한다. (#53, #335, #678) 다이어리 업로드는 회원 위치 게이트 안에서 동의 세대를 읽고, 동의를 기록할 때 업로드 트랜잭션에서 같은지 다시 본다. 그래서 전체 철회 수락 전에 만든 업로드는 철회의 사진 파기 범위에 든다. (#776)
- 지도 핀은 업로드만으로 만들지 않는다. 일기 저장 트랜잭션에서 diary가 map 입력 포트로 연결한다. ([사진 위치 연동](../map/photo-location.md), #44)
- 마지막 참조가 사라진 파일은 DELETING으로 두고 작업자가 지운다. 저장소 장애는 재시도하고, 이미 없는 파일 삭제는 성공으로 본다. 잘못된 참조 수만 보고 지우지 않도록 삭제 직전에 각 도메인의 참조 확인 포트를 부른다. (#33)
- 가족이 나간 뒤의 새 요청은 거부하지만, 이미 내려받은 파일을 회수하지는 않는다. (#33, #133)

## 데이터 구조 요약

`media_assets` 테이블(상세는 [업로드 설계](upload.md#데이터-구조와-상태))

| 컬럼 | 설명 |
| --- | --- |
| `id` | 외부에 보이는 파일 ID |
| `uploader_member_id`, `pet_id`, `purpose` | 누가, 어느 반려동물의 어떤 기능에 올렸는지. 만든 뒤 바꾸지 않는다. 등록 전 `PET_PROFILE`만 `pet_id`를 한 번 채운다 (#627) |
| `registration_upload` | 반려동물 등록 전 프로필 사진 업로드 여부 (#627) |
| `media_type` | `IMAGE` / `AUDIO` |
| `original_filename`, `declared_mime_type`, `declared_size_bytes` | 요청값. 검증 전에는 믿지 않고, 파일명은 경로로 쓰지 않는다 |
| 검증 값 | 실제 MIME·크기·재생 시간·가로·세로, 저장 키 |
| 위치 동의 | 세션을 만들 때 묶은 동의 여부·정책 버전 (#678) |
| `status`, `failure_reason`, `version` | 상태·실패 사유·조건부 갱신 버전 |
| `reference_count` | 일기·답변 등 첨부 연결 수. 0일 때만 정리한다 |
| `created_at`, `expires_at`, `ready_at`, `unattached_expires_at`, `deleted_at` | 세션과 미연결 파일의 수명 |

| 테이블 | 설명 |
| --- | --- |
| `media_asset_location` | 다이어리 사진의 비공개 GPS 후보와 주소. 일반 응답에서 빠진다 (#33, #678) |
| `media_validation_jobs` | 검증·정리 작업. 임대·시도 수·오류를 남긴다 (#33) |

첨부 연결 테이블은 각 도메인이 갖는다: diary의 `diary_attachments`, question의 `question_answer_attachment`.

## 아직 정하지 않은 것

- 외부 테스터를 받기 전 백업 일정·보관 기간·DB와 볼륨의 일관성·복구 절차 (#47)
- 디스크 사용량 경보 기준
- 악성코드 검사 도구
- 범위 밖으로 둔 것: 영상, S3·이어 올리기, CDN, 음성 전사·파형 분석, 이미 내려받은 파일 회수
