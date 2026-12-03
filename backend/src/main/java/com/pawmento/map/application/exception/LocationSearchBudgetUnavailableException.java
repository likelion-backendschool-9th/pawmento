package com.pawmento.map.application.exception;
import com.pawmento.global.exception.StorageUnavailableException;
public final class LocationSearchBudgetUnavailableException extends StorageUnavailableException {
  public LocationSearchBudgetUnavailableException(Throwable cause) {
    super("검색을 준비하지 못했어요. 잠시 후 다시 시도해 주세요.", cause);
  }
}
