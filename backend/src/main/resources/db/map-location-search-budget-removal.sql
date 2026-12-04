-- 다이어리 위치 검색을 중단해(#568) 호출 예산 테이블을 쓰지 않는다. ddl-auto update는 엔티티를 지워도 테이블을 남기므로 기동 때 지운다 (#682).
DROP TABLE IF EXISTS map_location_search_budget;
