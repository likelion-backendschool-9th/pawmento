package com.pawmento.community.application.port.out;

public interface WritePostBookmarksPort {

	void add(Long postId, Long memberId);

	void remove(Long postId, Long memberId);

	void deleteByPost(Long postId);

	void deleteByMember(Long memberId);

}
