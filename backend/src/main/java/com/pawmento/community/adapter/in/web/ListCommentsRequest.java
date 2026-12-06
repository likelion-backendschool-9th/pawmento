package com.pawmento.community.adapter.in.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

record ListCommentsRequest(
		@Min(value = 1, message = SIZE_MESSAGE)
		@Max(value = ListPostsRequest.MAX_SIZE, message = SIZE_MESSAGE)
		Integer size,

		@Min(value = 1, message = "cursor는 1 이상으로 보내 주세요.")
		Long cursor) {

	private static final String SIZE_MESSAGE = "size는 1~" + ListPostsRequest.MAX_SIZE + " 사이로 보내 주세요.";

	int sizeOrDefault() {
		return size == null ? ListPostsRequest.DEFAULT_SIZE : size;
	}

}
