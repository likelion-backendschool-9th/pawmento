package com.pawmento.media.application.port.out;

/** 트랜잭션 프록시의 커밋 실패도 기술 예외를 아는 영속성 경계에서 분류한다. */
public interface ClassifyMediaPersistenceFailurePort {
  boolean isTransientFailure(Throwable failure);
}
