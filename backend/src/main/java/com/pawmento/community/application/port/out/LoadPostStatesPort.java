package com.pawmento.community.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Set;

// 지운 글도 포함해 글 id와 삭제 시각을 읽는다. 행이 없는 id는 결과에 없다
public interface LoadPostStatesPort {

	List<PostDeletion> findDeletions(Set<Long> postIds);

	// deletedAt이 null이면 지우지 않은 글이다
	record PostDeletion(Long postId, Instant deletedAt) {
	}

}
