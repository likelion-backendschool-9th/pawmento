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
		communityAccess.requireWriteAccess(memberId);
		lockVisiblePost(postId);
		writePostLikesPort.add(postId, memberId);
		return new Result(true, loadPostLikesPort.load(postId, memberId).likeCount());
	}

	@Override
	public Result unlike(Long memberId, Long postId) {
		// 좋아요 취소는 남에게 보이는 것을 늘리지 않아 정지 중에도 된다 (#1017-R3)
		communityAccess.requireAccess(memberId);
		lockVisiblePost(postId);
		writePostLikesPort.remove(postId, memberId);
		return new Result(false, loadPostLikesPort.load(postId, memberId).likeCount());
	}

	private void lockVisiblePost(Long postId) {
		loadPostPort.findVisibleByIdForInteraction(postId).orElseThrow(PostNotFoundException::new);
	}

}
