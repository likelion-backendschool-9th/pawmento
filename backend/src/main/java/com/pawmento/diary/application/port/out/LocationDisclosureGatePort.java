package com.pawmento.diary.application.port.out;

import java.util.function.Supplier;

public interface LocationDisclosureGatePort {
  <T> T execute(Long petId, Supplier<T> action);

  void requireHealthy();
}
