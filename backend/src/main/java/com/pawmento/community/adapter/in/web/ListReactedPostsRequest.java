package com.pawmento.community.adapter.in.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

record ListReactedPostsRequest(
		@Min(value = 1, message = ListPostsRequest.SIZE_MESSAGE)
		@Max(value = ListPostsRequest.MAX_SIZE, message = ListPostsRequest.SIZE_MESSAGE)
		Integer size,

		@Min(value = 1, message = ListPostsRequest.CURSOR_MESSAGE)
		Long cursor) {

	int sizeOrDefault() {
		return size == null ? ListPostsRequest.DEFAULT_SIZE : size;
	}

}
