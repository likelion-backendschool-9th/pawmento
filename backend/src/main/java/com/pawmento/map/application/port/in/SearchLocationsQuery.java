package com.pawmento.map.application.port.in;

import com.pawmento.map.application.exception.InvalidLocationSearchRequestException;

/** 인증 경계에서 받은 회원 ID와 검색 입력. 원문 검색어를 로그에 출력하지 않는다. */
public record SearchLocationsQuery(Long memberId, Long petId, Kind kind, String query) {
  public enum Kind { ADDRESS, PLACE }

  public SearchLocationsQuery {
    if (memberId == null || memberId <= 0 || petId == null || petId <= 0
        || kind == null || query == null) {
      throw new InvalidLocationSearchRequestException();
    }
    // strip 전에 검사해 앞뒤 줄바꿈·탭도 조용히 지우지 않고 거부한다.
    if (query.codePoints().anyMatch(c -> Character.isISOControl(c)
        || (c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE))) {
      throw new InvalidLocationSearchRequestException();
    }
    query = query.strip();
    int length = query.codePointCount(0, query.length());
    if (length < 1 || length > 100) {
      throw new InvalidLocationSearchRequestException();
    }
  }

  @Override
  public String toString() {
    return "SearchLocationsQuery[redacted]";
  }
}
