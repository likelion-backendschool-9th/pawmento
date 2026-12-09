package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.exception.DiaryLocationShareConflictException;
import com.pawmento.diary.application.exception.DiaryLocationWriteProofException;
import com.pawmento.global.error.ErrorCode;
import com.pawmento.global.error.ErrorResponse;
import com.pawmento.global.security.LoginMember;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/diaries")
@RequiredArgsConstructor
public class DiaryController {
  private final CreateDiaryEntryUseCase create;
  private final GetDiaryEntryUseCase get;
  private final EditDiaryEntryUseCase edit;
  private final DeleteDiaryEntryUseCase deletion;
  private final ListDiaryEntriesUseCase list;
  private final GetDiaryCalendarUseCase calendar;
  private final GetDiarySummaryUseCase summary;
  private final GetDiaryLocationCandidateUseCase candidates;
  private final RevokeDiaryLocationConsentUseCase consents;

  private final GetDiaryFileUseCase files;
  private final IssueDiaryLocationSharePreviewUseCase sharePreview;
  private final IssueDiaryLocationWriteProofUseCase writeProof;

  @GetMapping("/location-write-proof")
  ResponseEntity<java.util.Map<String, Boolean>> locationWritePolicy() {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(java.util.Map.of("accountBased", writeProof.accountBased()));
  }

  @PostMapping("/location-write-proof")
  ResponseEntity<IssueDiaryLocationWriteProofUseCase.Proof> locationWriteProof(
      @LoginMember Long memberId, HttpServletRequest http) {
    Long petId = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(writeProof.issue(memberId, petId));
  }

  @ExceptionHandler(DiaryLocationWriteProofException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  ErrorResponse writeProofConflict(DiaryLocationWriteProofException cause) {
    return new ErrorResponse(ErrorCode.DIARY_LOCATION_WRITE_PROOF_REQUIRED, cause.getMessage());
  }

  @ExceptionHandler(DiaryLocationShareConflictException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  ErrorResponse shareConflict(DiaryLocationShareConflictException cause) {
    return new ErrorResponse(ErrorCode.DIARY_LOCATION_SHARE_CONFLICT, cause.getMessage());
  }

  @PostMapping("/location-share-preview")
  ResponseEntity<DiaryLocationShareResponse> locationSharePreview(
      @LoginMember Long memberId, HttpServletRequest http) {
    Long petId = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(DiaryLocationShareResponse.from(
            sharePreview.issue(new IssueDiaryLocationSharePreviewCommand(memberId, petId))));
  }

  @PostMapping("/location-consents/{assetId}/revoke")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void revokeConsent(
      @LoginMember Long memberId, HttpServletRequest http, @PathVariable Long assetId) {
    DiaryRequestValues.id(assetId);
    Long pet = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    consents.revoke(new RevokeDiaryLocationConsentCommand(memberId, pet, assetId));
  }

  @PostMapping("/location-candidates")
  DiaryLocationCandidateResponse candidates(
      @LoginMember Long memberId,
      HttpServletRequest http,
      @Valid @RequestBody GetDiaryLocationCandidateRequest r) {
    Long pet = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    return DiaryLocationCandidateResponse.from(
        candidates.get(
            new GetDiaryLocationCandidateQuery(
                memberId, pet, r.attachmentIds(), r.diaryId(), r.version())));
  }

  @GetMapping
  DiaryEntriesPageResponse list(@LoginMember Long memberId, HttpServletRequest http) {
    var query =
        DiaryQueryParameters.parse(
            http.getQueryString(),
            "petId",
            "date",
            "from",
            "to",
            "authorMemberId",
            "page",
            "size");
    return DiaryEntriesPageResponse.from(
        list.list(
            ListDiaryEntriesQuery.of(
                memberId,
                query.petId(),
                query.date("date"),
                query.date("from"),
                query.date("to"),
                query.optionalId("authorMemberId"),
                query.integer("page", 0),
                query.integer("size", 20))));
  }

  @GetMapping("/calendar")
  DiaryCalendarResponse calendar(@LoginMember Long memberId, HttpServletRequest http) {
    var query = DiaryQueryParameters.parse(http.getQueryString(), "petId", "month");
    return DiaryCalendarResponse.from(
        calendar.get(new GetDiaryCalendarQuery(memberId, query.petId(), query.month())));
  }

  @GetMapping("/summary")
  DiarySummaryResponse summary(@LoginMember Long memberId, HttpServletRequest http) {
    Long pet = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    return DiarySummaryResponse.from(summary.get(new GetDiarySummaryQuery(memberId, pet)));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  DiaryEntryResponse create(
      @LoginMember Long memberId,
      HttpServletRequest http,
      @Valid @RequestBody CreateDiaryEntryRequest request) {
    Long petId = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    return DiaryEntryResponse.from(
        create.create(
            CreateDiaryEntryCommand.withTitle(
                memberId,
                petId,
                request.content() == null ? "" : request.content(),
                request.recordedDate(),
                request.features(),
                request.title())));
  }

  @GetMapping("/{diaryId}")
  DiaryEntryResponse get(
      @LoginMember Long memberId, HttpServletRequest http, @PathVariable Long diaryId) {
    Long petId = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    DiaryRequestValues.id(diaryId);
    return DiaryEntryResponse.from(get.get(new GetDiaryEntryQuery(memberId, petId, diaryId)));
  }

  @PatchMapping("/{diaryId}")
  DiaryEntryResponse edit(
      @LoginMember Long memberId,
      HttpServletRequest http,
      @PathVariable Long diaryId,
      @Valid @RequestBody EditDiaryEntryRequest request) {
    Long petId = DiaryQueryParameters.parse(http.getQueryString(), "petId").petId();
    DiaryRequestValues.id(diaryId);
    return DiaryEntryResponse.from(
        edit.edit(
            new EditDiaryEntryCommand(
                memberId,
                petId,
                diaryId,
                request.content(),
                request.recordedDate(),
                request.version(),
                request.features(),
                request.titleChange())));
  }

  @DeleteMapping("/{diaryId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@LoginMember Long memberId, @PathVariable Long diaryId, HttpServletRequest http) {
    var query = DiaryQueryParameters.parse(http.getQueryString(), "petId", "version");
    Long petId = query.petId();
    DiaryRequestValues.id(diaryId);
    deletion.delete(new DeleteDiaryEntryCommand(memberId, petId, diaryId, query.version()));
  }

  @GetMapping({"/{diaryId}/attachments/{assetId}", "/{diaryId}/attachments/{assetId}/thumbnail"})
  ResponseEntity<Resource> file(
      @LoginMember Long memberId,
      @PathVariable Long diaryId,
      @PathVariable Long assetId,
      HttpServletRequest request) {
    var pet = DiaryQueryParameters.parse(request.getQueryString(), "petId").petId();
    DiaryRequestValues.id(diaryId);
    DiaryRequestValues.id(assetId);
    var r =
        files.get(
            new GetDiaryFileQuery(
                memberId, pet, diaryId, assetId, request.getRequestURI().endsWith("/thumbnail")));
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
    return response.body(new DiaryFileResource(r));
  }
}
