package com.pawmento.map.application.port.out;
import com.pawmento.map.application.port.in.SearchLocationsResult;
public interface SearchAddressPort {
  SearchLocationsResult search(String query);
}
