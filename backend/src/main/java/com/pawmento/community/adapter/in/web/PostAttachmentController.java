package com.pawmento.community.adapter.in.web;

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

import com.pawmento.community.application.port.in.GetPostAttachmentQuery;
import com.pawmento.community.application.port.in.GetPostAttachmentUseCase;
import com.pawmento.community.application.port.in.GetPostAttachmentUseCase.File;
import com.pawmento.global.security.LoginMember;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/posts/{postId}/attachments/{assetId}")
@RequiredArgsConstructor
class PostAttachmentController {

	private final GetPostAttachmentUseCase attachments;

	@GetMapping("/content")
	ResponseEntity<Resource> content(@LoginMember Long memberId, @PathVariable Long postId,
			@PathVariable Long assetId, HttpServletRequest request) {
		return file(attachments.get(new GetPostAttachmentQuery(memberId, postId, assetId, false)), request);
	}

	@GetMapping("/thumbnail")
	ResponseEntity<Resource> thumbnail(@LoginMember Long memberId, @PathVariable Long postId,
			@PathVariable Long assetId, HttpServletRequest request) {
		return file(attachments.get(new GetPostAttachmentQuery(memberId, postId, assetId, true)), request);
	}

	private ResponseEntity<Resource> file(File file, HttpServletRequest request) {
		var response = ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(file.mimeType()))
			.header("X-Content-Type-Options", "nosniff")
			.header(HttpHeaders.CACHE_CONTROL, "private, no-store")
			.header(HttpHeaders.ACCEPT_RANGES, "bytes")
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(file.filename()).build().toString());
		if (request.getMethod().equals("HEAD")) {
			return response.contentLength(file.sizeBytes()).build();
		}
		return response.body(new AttachmentResource(file));
	}

	private static final class AttachmentResource extends AbstractResource {
		private final File file;

		private AttachmentResource(File file) {
			this.file = file;
		}

		@Override
		public String getDescription() {
			return file.filename();
		}

		@Override
		public String getFilename() {
			return file.filename();
		}

		@Override
		public long contentLength() {
			return file.sizeBytes();
		}

		@Override
		public InputStream getInputStream() {
			return file.content().get();
		}
	}
}
