package com.pawmento.map.application.port.in;
import java.util.List;

/** 공급자 DTO와 별개인 결과. 원문·좌표를 로그에 출력하지 않는다. */
public record SearchLocationsResult(SearchLocationsQuery.Kind kind, Source source, List<Item> items) {
  public enum Source { NAVER_MAPS, NAVER_LOCAL }
  public SearchLocationsResult {
    if (kind == null || source == null || items == null || items.size() > 5
        || (kind == SearchLocationsQuery.Kind.ADDRESS ? source != Source.NAVER_MAPS : source != Source.NAVER_LOCAL))
      throw new IllegalArgumentException("Invalid search result");
    items = List.copyOf(items);
  }
  public record Item(String name, String roadAddress, String jibunAddress,
      double latitude, double longitude, String sourceUrl) {
    public Item {
      if (name == null || name.isBlank() || !Double.isFinite(latitude) || !Double.isFinite(longitude)
          || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180)
        throw new IllegalArgumentException("Invalid search item");
    }
    @Override public String toString() { return "LocationSearchItem[redacted]"; }
  }
  @Override public String toString() { return "SearchLocationsResult[redacted]"; }
}
