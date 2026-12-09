package com.pawmento.community.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.pawmento.community.application.port.in.PostResult;
import com.pawmento.global.web.ApiPaths;

// authorTag가 null이면 탈퇴한 작성자다. 화면은 작성자 링크를 걸지 않는다 (#361-S18)
public record PostResponse(
		Long postId,
		String category,
		String categoryName,
		String title,
		String body,
		Long authorId,
		String authorNickname,
		String authorTag,
		String authorAvatarUrl,
		Instant createdAt,
		Instant updatedAt,
		List<Attachment> attachments,
		Long commentCount,
		Long viewCount,
		Long likeCount,
		Boolean liked,
		Long bookmarkCount,
		Boolean bookmarked,
		boolean hidden,
		String hiddenNotice) {

	static PostResponse from(PostResult result) {
		return new PostResponse(result.postId(), result.category(), result.categoryName(), result.title(),
				result.body(), result.authorId(), result.authorNickname(), result.authorTag(), result.authorAvatarUrl(),
				result.createdAt(), result.updatedAt(), result.attachmentIds().stream()
						.map(id -> Attachment.from(result.postId(), id)).toList(),
				result.commentCount(), result.viewCount(), result.likeCount(),
				result.liked(), result.bookmarkCount(), result.bookmarked(), result.hidden(), result.hiddenNotice());
	}

	public record Attachment(Long assetId, String contentUrl, String thumbnailUrl) {

		static Attachment from(Long postId, Long assetId) {
			String path = ApiPaths.V1 + "/posts/" + postId + "/attachments/" + assetId;
			return new Attachment(assetId, path + "/content", path + "/thumbnail");
		}
	}

}
