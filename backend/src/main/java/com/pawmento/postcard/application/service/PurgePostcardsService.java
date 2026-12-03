package com.pawmento.postcard.application.service;

import com.pawmento.postcard.application.port.in.PurgePostcardsUseCase;
import com.pawmento.postcard.application.port.out.PurgePostcardsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// DeletePostcardService는 파일을 바로 지워 트랜잭션 안의 호출을 거절한다(Propagation.NEVER).
// 하드 삭제는 한 트랜잭션에서 회원과 함께 지워야 하므로 행만 지우고, 파일은 커밋 뒤 정리 작업에 맡긴다.
// 만드는 중인 엽서도 지운다. 생성 작업은 행이 없으면 받은 그림을 저장하지 않는다
@Service
@RequiredArgsConstructor
public class PurgePostcardsService implements PurgePostcardsUseCase {
  private final PurgePostcardsPort purge;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteWrittenBy(Long memberId) {
    purge.deleteWrittenBy(memberId);
    purge.deleteUsageOf(memberId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteOfPet(Long petId) {
    purge.deleteOfPet(petId);
  }
}
