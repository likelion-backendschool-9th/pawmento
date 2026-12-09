package com.pawmento.community.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface LoadPostViewCountsPort {

	Map<Long, Long> loadByPostIds(Collection<Long> postIds);

	default long load(Long postId) {
		return loadByPostIds(List.of(postId)).getOrDefault(postId, 0L);
	}

}
