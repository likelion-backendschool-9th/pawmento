package com.pawmento.map.application.service;

import com.pawmento.map.application.exception.InvalidLocationSearchRequestException;
import com.pawmento.map.application.port.in.PrepareLocationSearchUseCase;
import com.pawmento.map.application.port.in.SearchLocationsQuery;
import com.pawmento.map.application.port.out.CheckMapPinReadAccessPort;
import java.util.Objects;

/** 실제 검색 연결 단계에서 조립한다. 공급자 없는 제품 빈은 등록하지 않는다. */
public final class PrepareLocationSearchService implements PrepareLocationSearchUseCase {
  private final CheckMapPinReadAccessPort access;

  public PrepareLocationSearchService(CheckMapPinReadAccessPort access) {
    this.access = Objects.requireNonNull(access);
  }

  @Override
  public void prepare(SearchLocationsQuery query) {
    if (query == null) throw new InvalidLocationSearchRequestException();
    access.requireAccess(query.memberId(), query.petId());
  }
}
