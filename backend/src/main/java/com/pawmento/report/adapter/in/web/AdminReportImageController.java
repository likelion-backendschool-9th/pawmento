package com.pawmento.report.adapter.in.web;

import java.io.IOException;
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
import com.pawmento.report.adapter.in.web.exception.InvalidReportIdException;
import com.pawmento.report.adapter.in.web.exception.InvalidReportImageIdException;
import com.pawmento.report.application.port.in.GetReportImageUseCase;
import com.pawmento.report.application.port.in.GetReportImageUseCase.File;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 신고 당시 글 이미지 (#865-R2). 응답 헤더는 커뮤니티 첨부 경로(PostAttachmentController)와 같다.
// GET 매핑은 HEAD도 받는다
@RestController
@RequestMapping("/admin/reports/{reportId}/images/{assetId}")
@RequiredArgsConstructor
class AdminReportImageController {

	private final GetReportImageUseCase images;

	@GetMapping("/content")
	ResponseEntity<Resource> content(@LoginMember Long memberId, @PathVariable("reportId") String reportId,
			@PathVariable("assetId") String assetId, HttpServletRequest request) {
		return file(read(memberId, reportId, assetId, false), request);
	}

	@GetMapping("/thumbnail")
	ResponseEntity<Resource> thumbnail(@LoginMember Long memberId, @PathVariable("reportId") String reportId,
			@PathVariable("assetId") String assetId, HttpServletRequest request) {
		return file(read(memberId, reportId, assetId, true), request);
	}

	private File read(Long memberId, String reportId, String assetId, boolean thumbnail) {
		Long report = positiveLong(reportId);
		if (report == null) {
			throw new InvalidReportIdException();
		}
		Long asset = positiveLong(assetId);
		if (asset == null) {
			throw new InvalidReportImageIdException();
		}
		return images.get(memberId, report, asset, thumbnail);
	}

	// 경로는 문자열로 받아 숫자 형식·범위 오류를 같은 400 문구로 돌려준다. 상세 경로(AdminReportController)와 같은 규칙이다
	private static Long positiveLong(String raw) {
		if (!raw.matches("[0-9]{1,19}")) {
			return null;
		}
		try {
			long id = Long.parseLong(raw);
			return id > 0 ? id : null;
		}
		catch (NumberFormatException e) {
			return null;
		}
	}

	private static ResponseEntity<Resource> file(File file, HttpServletRequest request) {
		var response = ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(file.mimeType()))
			.header("X-Content-Type-Options", "nosniff")
			.header(HttpHeaders.CACHE_CONTROL, "private, no-store")
			.header(HttpHeaders.ACCEPT_RANGES, "bytes")
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename(file.filename()).build().toString());
		if (request.getMethod().equals("HEAD")) {
			// media가 확인과 함께 파일을 열어 두므로 본문을 보내지 않을 때는 닫는다
			closeQuietly(file);
			return response.contentLength(file.sizeBytes()).build();
		}
		return response.body(new ImageResource(file));
	}

	private static void closeQuietly(File file) {
		try (InputStream ignored = file.content().get()) {
			// 닫기만 한다
		}
		catch (IOException ignored) {
			// 이미 응답 헤더만 보내므로 닫기 실패는 응답에 영향이 없다
		}
	}

	private static final class ImageResource extends AbstractResource {

		private final File file;

		private ImageResource(File file) {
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
