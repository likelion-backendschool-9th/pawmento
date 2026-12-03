package com.pawmento.map.application.port.in;

/**
 * 검색 입력과 현재 가족 접근을 확인하는 재사용 가능한 준비 단계.
 * 후속 SearchLocationsUseCase의 검색 실행 흐름에서 호출하며 이 포트 자체는 결과를 조회하지 않는다.
 */
public interface PrepareLocationSearchUseCase {
  void prepare(SearchLocationsQuery query);
}
