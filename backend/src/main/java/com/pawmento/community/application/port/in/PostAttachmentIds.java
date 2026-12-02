package com.pawmento.community.application.port.in;

import java.util.HashSet;
import java.util.List;

import com.pawmento.community.domain.exception.InvalidPostException;

final class PostAttachmentIds {

	private PostAttachmentIds() {
	}

	static List<Long> copy(List<Long> ids) {
		if (ids == null) {
			return null;
		}
		if (ids.size() > 5 || ids.stream().anyMatch(id -> id == null || id <= 0)
				|| new HashSet<>(ids).size() != ids.size()) {
			throw new InvalidPostException("서로 다른 이미지 번호를 최대 5개까지 보낼 수 있어요.");
		}
		return List.copyOf(ids);
	}
}
