package com.pawmento.community.application.service;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.ListPostStatesUseCase;
import com.pawmento.community.application.port.in.PostStateResult;
import com.pawmento.community.application.port.in.PostStateResult.State;
import com.pawmento.community.application.port.out.LoadPostStatesPort;
import com.pawmento.community.application.port.out.LoadPostStatesPort.PostStateRow;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListPostStatesService implements ListPostStatesUseCase {

	private final LoadPostStatesPort loadPostStatesPort;

	@Override
	@Transactional(readOnly = true)
	public List<PostStateResult> list(Set<Long> postIds) {
		if (postIds.isEmpty()) {
			return List.of();
		}
		return loadPostStatesPort.findStateRows(postIds)
			.stream()
			.map(post -> new PostStateResult(post.postId(), stateOf(post), post.version()))
			.toList();
	}

	private static State stateOf(PostStateRow post) {
		if (post.deletedAt() != null) {
			return State.DELETED;
		}
		return post.hiddenAt() != null ? State.HIDDEN : State.VISIBLE;
	}

}
