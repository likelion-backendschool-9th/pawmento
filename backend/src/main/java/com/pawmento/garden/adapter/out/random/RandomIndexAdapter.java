package com.pawmento.garden.adapter.out.random;

import com.pawmento.garden.application.port.out.PickRandomIndexPort;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

@Component
class RandomIndexAdapter implements PickRandomIndexPort {
  @Override
  public int pick(int bound) {
    return ThreadLocalRandom.current().nextInt(bound);
  }
}
