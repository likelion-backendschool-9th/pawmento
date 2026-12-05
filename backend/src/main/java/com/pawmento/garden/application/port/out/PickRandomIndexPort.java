package com.pawmento.garden.application.port.out;

public interface PickRandomIndexPort {
  /** 0 이상 bound 미만의 순번 하나를 고른다. */
  int pick(int bound);
}
