package com.pawmento.community.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.PostNotFoundException;
import com.pawmento.community.application.port.in.PostLikeUseCase;
import com.pawmento.community.application.port.out.LoadPostLikesPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.WritePostLikesPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class PostLikeService implements PostLikeUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadPostLikesPort loadPostLikesPort;
	private final WritePostLikesPort writePostLikesPort;

	@Override
	public Result like(Long memberId, Long postId) {
		lockVisiblePost(memberId, postId);
		writePostLikesPort.add(postId, memberId);
		return new Result(true, loadPostLikesPort.load(postId, memberId).likeCount());
	}

	@Override
	public Result unlike(Long memberId, Long postId) {
		lockVisiblePost(memberId, postId);
		writePostLikesPort.remove(postId, memberId);
		return new Result(false, loadPostLikesPort.load(postId, memberId).likeCount());
	}

	private void lockVisiblePost(Long memberId, Long postId) {
		communityAccess.requireAccess(memberId);
		loadPostPort.findVisibleByIdForInteraction(postId).orElseThrow(PostNotFoundException::new);
	}

}
