package com.pawmento.map.application.service;
import com.pawmento.map.application.port.in.*;
import com.pawmento.map.application.port.out.*;
import com.pawmento.map.application.exception.LocationSearchUnavailableException;
import java.time.Clock;
import java.util.Objects;

/** 공급자·설정 어댑터가 준비되기 전 제품 빈으로 등록하지 않는다. 외부 요청에는 업무 트랜잭션을 열지 않는다. */
public final class SearchLocationsService implements SearchLocationsUseCase {
  private final PrepareLocationSearchUseCase preparation;
  private final LoadLocationSearchSettingsPort settings;
  private final ReserveLocationSearchBudgetPort budgets;
  private final SearchAddressPort addresses;
  private final SearchNamedPlacesPort places;
  private final Clock clock;
  public SearchLocationsService(PrepareLocationSearchUseCase preparation, LoadLocationSearchSettingsPort settings,
      ReserveLocationSearchBudgetPort budgets, SearchAddressPort addresses, SearchNamedPlacesPort places, Clock clock) {
    this.preparation = Objects.requireNonNull(preparation);
    this.settings = Objects.requireNonNull(settings);
    this.budgets = Objects.requireNonNull(budgets);
    this.addresses = Objects.requireNonNull(addresses);
    this.places = Objects.requireNonNull(places);
    this.clock = Objects.requireNonNull(clock);
  }
  public SearchLocationsResult search(SearchLocationsQuery query) {
    preparation.prepare(query);
    var configured = settings.load();
    if (configured == null || !configured.ready(query.kind())) throw new LocationSearchUnavailableException();
    budgets.reserve(query.memberId(), configured.policy(), clock.instant());
    var result = query.kind() == SearchLocationsQuery.Kind.ADDRESS
        ? addresses.search(query.query()) : places.search(query.query());
    if (result == null || result.kind() != query.kind()) throw new IllegalStateException("Unexpected search result kind");
    return result;
  }
}
