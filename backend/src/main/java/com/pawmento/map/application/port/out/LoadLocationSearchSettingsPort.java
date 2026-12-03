package com.pawmento.map.application.port.out;
import com.pawmento.map.domain.LocationSearchBudgetPolicy;
import com.pawmento.map.application.port.in.SearchLocationsQuery.Kind;
public interface LoadLocationSearchSettingsPort {
  Settings load();
  /** 준비 여부만 전달한다. 비밀키·원문 설정을 핵심 계층에 전달하지 않는다. */
  record Settings(boolean enabled, boolean addressReady, boolean placeReady, LocationSearchBudgetPolicy policy) {
    public boolean ready(Kind kind) {
      return enabled && policy != null && (kind == Kind.ADDRESS ? addressReady : placeReady);
    }
  }
}
