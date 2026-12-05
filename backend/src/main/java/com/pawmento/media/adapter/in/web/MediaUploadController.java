package com.pawmento.media.adapter.in.web;

import com.pawmento.global.security.LoginMember;
import com.pawmento.media.adapter.in.web.exception.*;
import com.pawmento.media.application.port.in.*;
import jakarta.servlet.http.HttpServletRequest;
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
    Long petId = MediaPetRequest.fromQuery(request.getQueryString()).petId();
    // 사진별 동의를 보내지 않으면 null로 넘겨 서버가 회원 동의로 정하게 한다 (#678-R1)
    Boolean consent = r.locationConsent() == null ? null : r.locationConsent().granted();
    return MediaUploadResponse.from(
        create.create(
            new CreateMediaUploadCommand(
                memberId,
                petId,
                r.purpose(),
                r.filename(),
                r.mimeType(),
                r.sizeBytes(),
                consent,
                r.locationConsent() == null ? null : r.locationConsent().policyVersion())));
  }

  @GetMapping("/{assetId}")
  MediaUploadResponse get(
      @LoginMember Long memberId, HttpServletRequest request, @PathVariable Long assetId) {
    Long petId = MediaPetRequest.fromQuery(request.getQueryString()).petId();
    return MediaUploadResponse.from(get.get(new GetMediaUploadQuery(memberId, petId, assetId)));
  }

  @PostMapping(path = "/{assetId}/content", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  MediaUploadResponse content(
      @LoginMember Long memberId,
      @PathVariable Long assetId,
      MultipartHttpServletRequest request) {
    Long petId = MediaPetRequest.fromQuery(request.getQueryString()).petId();
    var files = request.getMultiFileMap();
    var params = request.getParameterMap();
    // 파라미터 목록에는 주소 쿼리와 본문 글자 칸이 섞인다. 그래서 주소에서 읽은 petId를 기준으로,
    // 주소에 petId가 있으면 그 하나만, 없으면 아무것도 없어야 한다.
    // 본문 글자 칸으로 petId나 다른 값을 끼워 넣으면 거절한다 (#79, #361-S8)
    boolean onlyPetId =
        params.keySet().equals(java.util.Set.of("petId"))
            && request.getParameterValues("petId").length == 1;
    boolean allowed = petId == null ? params.isEmpty() : onlyPetId;
    if (files.size() != 1
        || !files.containsKey("file")
        || files.get("file").size() != 1
        || !allowed)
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
    Long petId = MediaPetRequest.fromQuery(request.getQueryString()).petId();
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
    Long petId = MediaPetRequest.fromQuery(request.getQueryString()).petId();
    deletion.delete(new DeleteMediaUploadCommand(memberId, petId, assetId));
  }
}
