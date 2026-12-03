package com.pawmento.community.adapter.in.web;

import java.util.ArrayList;
import java.util.List;

import com.pawmento.community.domain.exception.InvalidPostException;

import tools.jackson.databind.JsonNode;

final class PostAttachmentRequest {

	private PostAttachmentRequest() {
	}

	static List<Long> ids(JsonNode value) {
		if (value == null) {
			return null;
		}
		if (!value.isArray() || value.size() > 5) {
			throw new InvalidPostException("이미지 번호를 배열에 최대 5개까지 보낼 수 있어요.");
		}
		var ids = new ArrayList<Long>(value.size());
		for (JsonNode id : value) {
			if (!id.isIntegralNumber() || !id.canConvertToLong()) {
				throw new InvalidPostException("이미지 번호는 정수로 입력해 주세요.");
			}
			ids.add(id.longValue());
		}
		return ids;
	}
}
