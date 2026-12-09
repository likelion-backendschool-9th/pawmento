package com.pawmento.community.adapter.in.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.community.application.port.in.CreateCommentCommand;
import com.pawmento.community.application.port.in.CreateCommentUseCase;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeleteCommentCommand;
import com.pawmento.community.application.port.in.DeleteCommentUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.EditCommentCommand;
import com.pawmento.community.application.port.in.EditCommentUseCase;
import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.community.application.port.in.GetPostQuery;
import com.pawmento.community.application.port.in.GetPostUseCase;
import com.pawmento.community.application.port.in.ListAuthorPostsQuery;
import com.pawmento.community.application.port.in.ListAuthorPostsUseCase;
import com.pawmento.community.application.port.in.ListCommentsQuery;
import com.pawmento.community.application.port.in.ListCommentsUseCase;
import com.pawmento.community.application.port.in.ListPostCategoriesQuery;
import com.pawmento.community.application.port.in.ListPostCategoriesUseCase;
import com.pawmento.community.application.port.in.ListPostsQuery;
import com.pawmento.community.application.port.in.ListPostsUseCase;
import com.pawmento.community.application.port.in.ListReactedPostsQuery;
import com.pawmento.community.application.port.in.ListReactedPostsQuery.Reaction;
import com.pawmento.community.application.port.in.ListReactedPostsUseCase;
import com.pawmento.community.application.port.in.PostBookmarkUseCase;
import com.pawmento.community.application.port.in.PostLikeUseCase;
import com.pawmento.community.application.port.in.RegisterPostViewUseCase;
import com.pawmento.global.security.LoginMember;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/posts")
@RequiredArgsConstructor
public class PostController {

	private final CreatePostUseCase createPostUseCase;
	private final ListPostsUseCase listPostsUseCase;
	private final ListReactedPostsUseCase listReactedPostsUseCase;
	private final ListAuthorPostsUseCase listAuthorPostsUseCase;
	private final GetPostUseCase getPostUseCase;
	private final RegisterPostViewUseCase registerPostViewUseCase;
	private final EditPostUseCase editPostUseCase;
	private final DeletePostUseCase deletePostUseCase;
	private final PostLikeUseCase postLikeUseCase;
	private final PostBookmarkUseCase postBookmarkUseCase;
	private final ListPostCategoriesUseCase listPostCategoriesUseCase;
	private final CreateCommentUseCase createCommentUseCase;
	private final ListCommentsUseCase listCommentsUseCase;
	private final EditCommentUseCase editCommentUseCase;
	private final DeleteCommentUseCase deleteCommentUseCase;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	CreatePostResponse create(@LoginMember Long memberId, @Valid @RequestBody CreatePostRequest request) {
		return new CreatePostResponse(createPostUseCase
			.create(new CreatePostCommand(memberId, request.category(), request.title(), request.body(),
					PostAttachmentRequest.ids(request.attachmentIds()))));
	}

	// 카테고리 목록이나 작성자별 목록(#361-S3) 중 하나다. 둘 다 주거나 둘 다 없으면 400이다(#361-S4)
	@GetMapping
	PostPageResponse list(@LoginMember Long memberId, @Valid ListPostsRequest request) {
		if (request.authorId() != null) {
			return PostPageResponse.from(listAuthorPostsUseCase
				.list(new ListAuthorPostsQuery(memberId, request.authorId(), request.mediaFilter(), request.sizeOrDefault(),
						request.cursor())));
		}
		return PostPageResponse.from(listPostsUseCase
			.list(new ListPostsQuery(memberId, request.category(), request.sizeOrDefault(), request.cursor())));
	}

	@GetMapping("/liked")
	PostPageResponse liked(@LoginMember Long memberId, @Valid ListReactedPostsRequest request) {
		return PostPageResponse.from(listReactedPostsUseCase.listReacted(
			new ListReactedPostsQuery(memberId, Reaction.LIKE, request.sizeOrDefault(), request.cursor())));
	}

	@GetMapping("/bookmarked")
	PostPageResponse bookmarked(@LoginMember Long memberId, @Valid ListReactedPostsRequest request) {
		return PostPageResponse.from(listReactedPostsUseCase.listReacted(
			new ListReactedPostsQuery(memberId, Reaction.BOOKMARK, request.sizeOrDefault(), request.cursor())));
	}

	// 고정 경로라 Spring이 /{postId}보다 먼저 고른다
	@GetMapping("/categories")
	List<PostCategoryResponse> categories(@LoginMember Long memberId) {
		return listPostCategoriesUseCase.list(new ListPostCategoriesQuery(memberId)).stream()
			.map(PostCategoryResponse::from).toList();
	}

	@GetMapping("/{postId}")
	PostResponse get(@LoginMember Long memberId, @PathVariable Long postId) {
		return PostResponse.from(getPostUseCase.get(new GetPostQuery(memberId, postId)));
	}

	@PostMapping("/{postId}/views")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void registerView(@LoginMember Long memberId, @PathVariable Long postId) {
		registerPostViewUseCase.register(memberId, postId);
	}

	@PutMapping("/{postId}")
	PostResponse edit(@LoginMember Long memberId, @PathVariable Long postId,
			@Valid @RequestBody EditPostRequest request) {
		return PostResponse.from(editPostUseCase
			.edit(new EditPostCommand(memberId, postId, request.category(), request.title(), request.body(),
					PostAttachmentRequest.ids(request.attachmentIds()))));
	}

	@DeleteMapping("/{postId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@LoginMember Long memberId, @PathVariable Long postId) {
		deletePostUseCase.delete(new DeletePostCommand(memberId, postId));
	}

	@PutMapping("/{postId}/like")
	PostLikeUseCase.Result like(@LoginMember Long memberId, @PathVariable Long postId) {
		return postLikeUseCase.like(memberId, postId);
	}

	@DeleteMapping("/{postId}/like")
	PostLikeUseCase.Result unlike(@LoginMember Long memberId, @PathVariable Long postId) {
		return postLikeUseCase.unlike(memberId, postId);
	}

	@PutMapping("/{postId}/bookmark")
	PostBookmarkUseCase.Result bookmark(@LoginMember Long memberId, @PathVariable Long postId) {
		return postBookmarkUseCase.bookmark(memberId, postId);
	}

	@DeleteMapping("/{postId}/bookmark")
	PostBookmarkUseCase.Result unbookmark(@LoginMember Long memberId, @PathVariable Long postId) {
		return postBookmarkUseCase.unbookmark(memberId, postId);
	}

	@PostMapping("/{postId}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	CreateCommentResponse createComment(@LoginMember Long memberId, @PathVariable Long postId,
			@Valid @RequestBody CreateCommentRequest request) {
		return new CreateCommentResponse(createCommentUseCase
			.create(new CreateCommentCommand(memberId, postId, request.body())));
	}

	@GetMapping("/{postId}/comments")
	CommentPageResponse listComments(@LoginMember Long memberId, @PathVariable Long postId,
			@Valid ListCommentsRequest request) {
		return CommentPageResponse.from(listCommentsUseCase
			.list(new ListCommentsQuery(memberId, postId, request.sizeOrDefault(), request.cursor())));
	}

	@PutMapping("/{postId}/comments/{commentId}")
	CommentResponse editComment(@LoginMember Long memberId, @PathVariable Long postId, @PathVariable Long commentId,
			@Valid @RequestBody EditCommentRequest request) {
		return CommentResponse.from(editCommentUseCase
			.edit(new EditCommentCommand(memberId, postId, commentId, request.body())));
	}

	@DeleteMapping("/{postId}/comments/{commentId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteComment(@LoginMember Long memberId, @PathVariable Long postId, @PathVariable Long commentId) {
		deleteCommentUseCase.delete(new DeleteCommentCommand(memberId, postId, commentId));
	}

}
