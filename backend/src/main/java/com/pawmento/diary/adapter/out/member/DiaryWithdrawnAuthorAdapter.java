package com.pawmento.diary.adapter.out.member;

import com.pawmento.diary.application.port.out.LoadWithdrawnDiaryAuthorsPort;
import com.pawmento.member.application.port.in.FindWithdrawnMembersQuery;
import com.pawmento.member.application.port.in.FindWithdrawnMembersUseCase;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// member의 입력 포트로 다이어리 작성자의 탈퇴 여부를 읽는다 (#155-R7)
@Component
@RequiredArgsConstructor
class DiaryWithdrawnAuthorAdapter implements LoadWithdrawnDiaryAuthorsPort {
  private final FindWithdrawnMembersUseCase findWithdrawnMembers;

  @Override
  public Set<Long> findWithdrawn(Collection<Long> memberIds) {
    // 한 페이지에 같은 작성자가 여러 번 나오므로 겹치는 id를 빼고 묻는다
    List<Long> ids = memberIds.stream().distinct().toList();
    if (ids.isEmpty()) {
      return Set.of();
    }
    return findWithdrawnMembers.find(new FindWithdrawnMembersQuery(ids));
  }
}
