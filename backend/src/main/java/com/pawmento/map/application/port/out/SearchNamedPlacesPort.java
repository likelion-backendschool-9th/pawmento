package com.pawmento.map.application.port.out;
import com.pawmento.map.application.port.in.SearchLocationsResult;
public interface SearchNamedPlacesPort {
  SearchLocationsResult search(String query);
}
