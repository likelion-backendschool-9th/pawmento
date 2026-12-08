package com.pawmento.community.application.port.out;

public interface WritePostLikesPort {

	void add(Long postId, Long memberId);

	void remove(Long postId, Long memberId);

	void deleteByPost(Long postId);

	void deleteByMember(Long memberId);

}
