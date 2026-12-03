package com.pawmento.map.application.service;

import com.pawmento.map.application.port.in.PurgeLocationSearchBudgetsUseCase;
import com.pawmento.map.application.port.out.DeleteMemberLocationSearchBudgetsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PurgeLocationSearchBudgetsService implements PurgeLocationSearchBudgetsUseCase {
  private final DeleteMemberLocationSearchBudgetsPort budgets;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteWrittenBy(Long memberId) {
    if (memberId == null || memberId <= 0) throw new IllegalArgumentException("Member is required");
    budgets.deleteOfMember(memberId);
  }
}
