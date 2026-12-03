package com.pawmento.postcard.adapter.in.transaction;

import com.pawmento.postcard.application.port.in.RequestPostcardCommand;
import com.pawmento.postcard.application.port.in.RequestPostcardResult;
import com.pawmento.postcard.application.port.in.RequestPostcardUseCase;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// OSIV 세션을 잠시 떼어 내 원본을 읽을 때마다 DB 연결을 반환한다.
// 저장 트랜잭션에서 소유를 다시 확인할 때는 1차 캐시를 거치지 않고 DB에서 읽는다.
@Component
@RequiredArgsConstructor
public class PostcardRequestHandler {
  private final RequestPostcardUseCase requests;
  private final EntityManagerFactory entityManagerFactory;

  public RequestPostcardResult request(RequestPostcardCommand command) {
    var requestSession =
        TransactionSynchronizationManager.unbindResourceIfPossible(entityManagerFactory);
    try {
      return requests.request(command);
    } finally {
      if (requestSession != null) {
        TransactionSynchronizationManager.bindResource(entityManagerFactory, requestSession);
      }
    }
  }
}
