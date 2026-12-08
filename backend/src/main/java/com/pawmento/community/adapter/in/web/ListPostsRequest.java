package com.pawmento.community.adapter.in.web;

import com.pawmento.community.application.port.in.PostMediaFilter;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

// 목록 조회 조건. 쿼리 문자열로 받는다. 형식(필수, 범위)은 여기서 검사하고,
// 카테고리가 있는지와 쓰는 중인지는 서비스가 저장소를 보고 검사한다.
// 범위를 벗어나면 보정하지 않고 거절한다. 프론트엔드는 정해진 값만 보내므로 잘못된 호출을 드러낸다
// category(카테고리 목록)와 authorId(작성자별 목록, #361-S3) 중 정확히 하나를 보낸다 (#361-S4)
// media(IMAGE·TEXT)는 작성자별 목록에서만 받는다. IMAGE·TEXT가 아니거나 빈 값(media=)이면 400이다 (#361-S15).
// 빈 값을 null(전체)로 바꾸지 않도록 문자열로 받아 검사한 뒤 enum으로 바꾼다 (#625 리뷰)
record ListPostsRequest(
		String category,

		@Min(value = 1, message = "authorId는 1 이상으로 보내 주세요.")
		Long authorId,

		@Pattern(regexp = "IMAGE|TEXT", message = "media는 IMAGE나 TEXT로 보내 주세요.")
		String media,

		@Min(value = 1, message = SIZE_MESSAGE)
		@Max(value = MAX_SIZE, message = SIZE_MESSAGE)
		Integer size,

		@Min(value = 1, message = CURSOR_MESSAGE)
		Long cursor) {

	static final int DEFAULT_SIZE = 20;
	static final int MAX_SIZE = 50;
	static final String SIZE_MESSAGE = "size는 1~50 사이로 보내 주세요.";
	static final String CURSOR_MESSAGE = "cursor는 1 이상으로 보내 주세요.";

	// size를 보내지 않으면 20개씩 준다
	int sizeOrDefault() {
		return size == null ? DEFAULT_SIZE : size;
	}

	// 검사를 통과한 값만 enum으로 바꾼다. 생략하면 null(전체)이다
	PostMediaFilter mediaFilter() {
		return media == null ? null : PostMediaFilter.valueOf(media);
	}

	// 둘 다 없으면 기존처럼 카테고리를 고르라고 안내한다
	@AssertTrue(message = "카테고리를 선택해 주세요.")
	boolean isConditionGiven() {
		return hasCategory() || authorId != null;
	}

	@AssertTrue(message = "category와 authorId는 함께 보낼 수 없습니다.")
	boolean isSingleCondition() {
		return !(hasCategory() && authorId != null);
	}

	// 카테고리 목록은 이미지로 거르지 않는다 (#361-S4)
	@AssertTrue(message = "media는 authorId와 함께만 보낼 수 있습니다.")
	boolean isMediaWithAuthor() {
		return media == null || authorId != null;
	}

	private boolean hasCategory() {
		return category != null && !category.isBlank();
	}

}
