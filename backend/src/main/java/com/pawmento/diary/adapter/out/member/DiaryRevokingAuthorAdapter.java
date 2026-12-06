package com.pawmento.diary.adapter.out.member;

import com.pawmento.diary.application.port.out.LoadRevokingDiaryAuthorsPort;
import com.pawmento.member.application.port.in.FindLocationRevokingMembersQuery;
import com.pawmento.member.application.port.in.FindLocationRevokingMembersUseCase;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// member의 입력 포트로 다이어리 작성자의 전체 철회 처리 상태를 읽는다 (#776)
@Component
@RequiredArgsConstructor
class DiaryRevokingAuthorAdapter implements LoadRevokingDiaryAuthorsPort {
  private final FindLocationRevokingMembersUseCase findLocationRevokingMembers;

  @Override
  public Set<Long> findRevoking(Collection<Long> memberIds) {
    // 한 페이지에 같은 작성자가 여러 번 나오므로 겹치는 id를 빼고 묻는다
    List<Long> ids = memberIds.stream().distinct().toList();
    if (ids.isEmpty()) {
      return Set.of();
    }
    return findLocationRevokingMembers.find(new FindLocationRevokingMembersQuery(ids));
  }
}
