package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Map;

public interface PostAttachmentsPort {

	List<Long> findIds(Long postId);

	Map<Long, Long> findFirstIds(List<Long> postIds);

	boolean existsForVisiblePost(Long postId, Long assetId);

	void replace(Long postId, List<Long> attachmentIds);
}
