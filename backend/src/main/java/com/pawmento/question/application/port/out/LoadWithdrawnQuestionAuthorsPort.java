package com.pawmento.question.application.port.out;

import java.util.Collection;
import java.util.Set;

// 질문 답변 작성자 중 탈퇴 대기이거나 이미 지워진 회원 id를 한 번에 묻는다 (#155-R7)
public interface LoadWithdrawnQuestionAuthorsPort {
  Set<Long> findWithdrawn(Collection<Long> memberIds);
}
