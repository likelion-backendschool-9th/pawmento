# 다이어리 주소와 장소명 검색 (중단)

관련: [#271](https://github.com/likelion-backendschool-9th/pawmento/issues/271), 결정 [#568](https://github.com/likelion-backendschool-9th/pawmento/issues/568). 이전 계획 [#560](https://github.com/likelion-backendschool-9th/pawmento/issues/560)·[#585](https://github.com/likelion-backendschool-9th/pawmento/issues/585)·[#651](https://github.com/likelion-backendschool-9th/pawmento/issues/651)의 전문은 git 기록에 남아 있다.

## 정한 것

다이어리 위치 선택에 주소·장소명 검색을 넣지 않는다. 기존 결정("다이어리는 주소와 장소명 검색을 모두 포함한다", 사용자 결정)을 뒤집는 것으로, 다이어리 담당이 [#568에서 제안](https://github.com/likelion-backendschool-9th/pawmento/issues/568#issuecomment-7407297828)했고 지도 담당이 [#679 리뷰에서 동의](https://github.com/likelion-backendschool-9th/pawmento/pull/679#discussion_r4800269426)했다(2026-12-04). (고침 #568: 다이어리 위치 검색 중단)

- 검색 하나를 열려면 공급자 이용 조건(검색 결과의 일기 장기 보관·가족 재표시·출처 표시), 장소명 좌표의 단위, 공급자별 호출 예산과 초기화 시각, 만료 정리 스케줄러, 회원 위치 동의 세대와 분산 게이트가 모두 필요했다. 이 중 공급자 답변과 member 공통 계약은 다이어리 일정 안에서 확정할 수 없었다.
- 장소를 찾는 일은 [정보 지도 검색](place-search.md)이 맡는다. 다이어리 위치는 그날 어디 있었는지를 남기는 기록이라 사진 GPS와 지도에서 직접 고르는 핀으로 충분하다.
- 검색 결과를 일기에 저장하지 않으므로 공급자 데이터의 보관 제한을 따로 다루지 않는다.

## 유지하는 위치 동작

아래 동작은 바뀌지 않는다.

- 위치 동의한 사진의 GPS로 핀을 찍을지 고르는 AUTO/NONE — [사진 위치](photo-location.md)
- 지도를 움직여 가운데 핀으로 직접 고르는 수동 핀(MANUAL). 사진 위치를 고른 상태에서 열면 사진 위치에서 시작한다. 장소 이름은 직접 입력할 수 있고, 비우면 서버가 새 좌표의 주소를 채운다. 실서버에 연결한 작성 화면에는 검색 입력을 두지 않는다(데모 화면의 예시 검색은 유지). — [작성 화면 위치](../diary/frontend-location.md)
- 저장된 좌표의 주소 표시(Maps 역지오코딩) — [추억 지도](memory-location.md)
- 위치는 기존 diary 본문의 위치 하나로 저장한다.

사진별 위치 동의를 회원 위치 동의로 바꾸고 사진을 올리면 바로 AUTO 핀과 주소를 붙이는 변경은 [#678](https://github.com/likelion-backendschool-9th/pawmento/issues/678)에서 따로 계획한다. 이 문서는 검색 중단만 다룬다.

## 정리할 기존 코드

#588·#592·#611로 머지된 검색 기반은 공개 API와 공급자 호출 없이 비활성이었다. 쓰이지 않아 [#682](https://github.com/likelion-backendschool-9th/pawmento/issues/682)에서 지웠다.

- 입력 검증과 가족 접근: `PrepareLocationSearch*`, `SearchLocationsQuery`, `InvalidLocationSearchRequestException`
- 호출 예산: `LocationSearchBudget*`(JPA 엔티티·어댑터·저장소·정책), 예산 예약·설정·만료 삭제 포트, `CleanupLocationSearchBudgets*`, `SearchLocations*`, `SearchAddressPort`, `SearchNamedPlacesPort`, 검색 예외 3종
- 회원 하드 삭제 연동: `PurgeLocationSearchBudgets*`, `DeleteMemberLocationSearchBudgetsPort`와 `MemberRecordsPurgeAdapter`의 호출
- 프론트의 데모 예시 검색(`locationSearch.searchDemo`, `LocationPicker`의 `requireLiveMap`이 아닐 때 보이는 입력)은 지우지 않고 남겼다. 데모 화면 자체의 유지 여부는 [#168](https://github.com/likelion-backendschool-9th/pawmento/issues/168)을 따른다.
- `ddl-auto: update`라 엔티티를 지워도 기존 DB의 `map_location_search_budget` 테이블은 남는다. 그래서 `pets.breed` 제거와 같은 방식으로 기동 때 `db/map-location-search-budget-removal.sql`이 `DROP TABLE IF EXISTS`로 지운다. 카운터만 있던 테이블이라 보존할 데이터가 없다. (#682)

#682-S1 [테스트] 기존 DB에 `map_location_search_budget` 테이블이 있으면 기동 설정이 지우고, 다시 기동해도 건너뛰며 다른 테이블과 행은 그대로다

공통 429/503 기본 예외([#573](../backend-exceptions.md#요청-제한과-외부-서비스-장애-573))는 검색 전용이 아니므로 남긴다.

## 범위 밖

정보 지도 검색과 사진 GPS·수동 핀·역지오코딩의 동작 변경은 포함하지 않는다. 다이어리 검색이 다시 필요해지면 새 이슈에서 공급자 확인부터 시작한다.
