package com.pawmento.admin.application.port.in;

public interface GetActivationMetricsUseCase {
  ActivationMetricsResult get(GetActivationMetricsQuery query);
}
