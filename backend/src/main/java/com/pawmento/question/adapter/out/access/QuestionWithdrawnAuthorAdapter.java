package com.pawmento.question.adapter.out.access;

import com.pawmento.member.application.port.in.FindWithdrawnMembersQuery;
import com.pawmento.member.application.port.in.FindWithdrawnMembersUseCase;
import com.pawmento.question.application.port.out.LoadWithdrawnQuestionAuthorsPort;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// member의 입력 포트로 질문 답변 작성자의 탈퇴 여부를 읽는다 (#155-R7)
@Component
@RequiredArgsConstructor
class QuestionWithdrawnAuthorAdapter implements LoadWithdrawnQuestionAuthorsPort {
  private final FindWithdrawnMembersUseCase findWithdrawnMembers;

  @Override
  public Set<Long> findWithdrawn(Collection<Long> memberIds) {
    // 한 질문에 가족 여럿이 답하고, 같은 사람이 여러 번 나올 수 있어 겹치는 id를 빼고 묻는다
    List<Long> ids = memberIds.stream().distinct().toList();
    if (ids.isEmpty()) {
      return Set.of();
    }
    return findWithdrawnMembers.find(new FindWithdrawnMembersQuery(ids));
  }
}
