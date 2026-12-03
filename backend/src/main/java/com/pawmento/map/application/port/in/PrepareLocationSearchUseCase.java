package com.pawmento.map.application.port.in;

/** 공급자·예산 연결 전 공통 입력과 현재 가족 접근을 확인한다. */
public interface PrepareLocationSearchUseCase {
  void prepare(SearchLocationsQuery query);
}
