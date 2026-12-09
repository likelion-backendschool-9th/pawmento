package com.pawmento.member.adapter.in.web;

import java.io.InputStream;

import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.member.application.port.in.FeedProfilePhotoKind;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoQuery;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoUseCase;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoUseCase.Photo;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 피드의 프로필·커버 사진 (#1096). 로그인한 회원이면 볼 수 있다. 피드의 닉네임·소개를 볼 수 있는 범위와 같다.
// 경로의 kind는 FeedProfilePhotoKind.path()와 같아야 한다.
@RestController
@RequestMapping("/members/{memberId}/profile-photos/{kind:avatar|cover}")
@RequiredArgsConstructor
class FeedProfilePhotoController {

	private final GetFeedProfilePhotoUseCase photos;

	@GetMapping
	ResponseEntity<Resource> content(@LoginMember Long viewerId, @PathVariable Long memberId, @PathVariable String kind,
			HttpServletRequest request) {
		return file(photos.get(new GetFeedProfilePhotoQuery(memberId, FeedProfilePhotoKind.fromPath(kind), false)), request);
	}

	@GetMapping("/thumbnail")
	ResponseEntity<Resource> thumbnail(@LoginMember Long viewerId, @PathVariable Long memberId,
			@PathVariable String kind, HttpServletRequest request) {
		return file(photos.get(new GetFeedProfilePhotoQuery(memberId, FeedProfilePhotoKind.fromPath(kind), true)), request);
	}

	// 커뮤니티 글 사진(PostAttachmentController)과 같은 헤더로 내준다
	// 탈퇴 대기나 사진 삭제가 다음 요청부터 반영되도록 브라우저 캐시는 쓰지 않는다 (#1096 리뷰).
	private ResponseEntity<Resource> file(Photo photo, HttpServletRequest request) {
		var response = ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(photo.mimeType()))
			.header("X-Content-Type-Options", "nosniff")
			.header(HttpHeaders.CACHE_CONTROL, "private, no-store")
			.header(HttpHeaders.ACCEPT_RANGES, "bytes")
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename(photo.filename()).build().toString());
		if (request.getMethod().equals("HEAD")) {
			return response.contentLength(photo.sizeBytes()).build();
		}
		return response.body(new PhotoResource(photo));
	}

	private static final class PhotoResource extends AbstractResource {

		private final Photo photo;

		private PhotoResource(Photo photo) {
			this.photo = photo;
		}

		@Override
		public String getDescription() {
			return photo.filename();
		}

		@Override
		public String getFilename() {
			return photo.filename();
		}

		@Override
		public long contentLength() {
			return photo.sizeBytes();
		}

		@Override
		public InputStream getInputStream() {
			return photo.content().get();
		}
	}
}
