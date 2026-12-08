package com.pawmento.media.adapter.in.web;

import com.pawmento.global.security.LoginMember;
import com.pawmento.media.adapter.in.web.exception.*;
import com.pawmento.media.application.port.in.*;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@RestController
@RequestMapping("/media")
@RequiredArgsConstructor
public class MediaUploadController {
  private final CreateMediaUploadUseCase create;
  private final GetMediaUploadUseCase get;
  private final UploadMediaContentUseCase upload;
  private final GetMediaPreviewUseCase preview;
  private final DeleteMediaUploadUseCase deletion;

  @PostMapping(path = "/uploads", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  MediaUploadResponse create(
      @LoginMember Long memberId,
      HttpServletRequest request,
      @Valid @RequestBody CreateMediaUploadRequest r) {
    Long petId = MediaQueryParameters.fromQuery(request.getQueryString()).petId();
    return MediaUploadResponse.from(
        create.create(
            new CreateMediaUploadCommand(
                memberId,
                petId,
                r.purpose(),
                r.filename(),
                r.mimeType(),
                r.sizeBytes(),
                // 사진별 동의는 받지 않으므로 null로 넘겨 서버가 회원 동의로 정하게 한다 (#678-R1·S1)
                null,
                null)));
  }

  @GetMapping("/{assetId}")
  MediaUploadResponse get(
      @LoginMember Long memberId, HttpServletRequest request, @PathVariable Long assetId) {
    Long petId = MediaQueryParameters.fromQuery(request.getQueryString()).petId();
    return MediaUploadResponse.from(get.get(new GetMediaUploadQuery(memberId, petId, assetId)));
  }

  @PostMapping(path = "/{assetId}/content", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  MediaUploadResponse content(
      @LoginMember Long memberId,
      @PathVariable Long assetId,
      MultipartHttpServletRequest request) throws IOException, ServletException {
    Long petId = MediaQueryParameters.fromQuery(request.getQueryString()).petId();
    var files = request.getMultiFileMap();
    // URL 쿼리는 공통 파서가 읽고, 본문은 file 파트 하나만 허용한다 (#141).
    boolean extraPart = request.getParts().stream()
        .anyMatch(part -> !"file".equals(part.getName()) || part.getSubmittedFileName() == null);
    if (files.size() != 1
        || !files.containsKey("file")
        || files.get("file").size() != 1
        || extraPart)
      throw new InvalidMediaRequestException(
          InvalidMediaRequestException.Reason.SINGLE_FILE_REQUIRED);
    MultipartFile file = files.get("file").getFirst();
    try (var input = new MultipartMediaContent(file)) {
      return MediaUploadResponse.from(
          upload.upload(new UploadMediaContentCommand(memberId, petId, assetId, input)));
    }
  }

  @GetMapping({"/{assetId}/preview", "/{assetId}/thumbnail"})
  ResponseEntity<org.springframework.core.io.Resource> preview(
      @LoginMember Long memberId,
      @PathVariable Long assetId,
      HttpServletRequest request) {
    Long petId = MediaQueryParameters.fromQuery(request.getQueryString()).petId();
    boolean thumbnail = request.getRequestURI().endsWith("/thumbnail");
    var r = preview.get(new GetMediaPreviewQuery(memberId, petId, assetId, thumbnail));
    var response =
        ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(r.mimeType()))
            .header("X-Content-Type-Options", "nosniff")
            .header("Cache-Control", "private, no-store")
            .header("Accept-Ranges", "bytes")
            .header(
                "Content-Disposition",
                ContentDisposition.inline().filename(r.filename()).build().toString());
    if (request.getMethod().equals("HEAD")) return response.contentLength(r.sizeBytes()).build();
    return response.body(new MediaPreviewResource(r));
  }

  @DeleteMapping("/{assetId}")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void delete(
      @LoginMember Long memberId, HttpServletRequest request, @PathVariable Long assetId) {
    Long petId = MediaQueryParameters.fromQuery(request.getQueryString()).petId();
    deletion.delete(new DeleteMediaUploadCommand(memberId, petId, assetId));
  }
}
