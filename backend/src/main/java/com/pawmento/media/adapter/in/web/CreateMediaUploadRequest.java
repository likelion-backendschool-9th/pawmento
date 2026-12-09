package com.pawmento.media.adapter.in.web;

import jakarta.validation.constraints.*;

// 사진별 위치 동의(locationConsent)는 받지 않는다. 다이어리 사진은 서버가 회원의 위치정보 동의로 정한다.
// 필드가 오면 400이다. 받지 않는 필드를 조용히 무시하면 옛 화면이 동의를 보냈다고 여길 수 있다 (#678-S1)
public record CreateMediaUploadRequest(
        @NotBlank @Pattern(regexp = "DIARY_ATTACHMENT|QUESTION_ANSWER_ATTACHMENT|PET_PROFILE|COMMUNITY_POST_ATTACHMENT|MEMBER_PROFILE") String purpose,
    @NotBlank @Size(max = 255) String filename,
    @NotBlank @Size(max = 100) String mimeType,
    @NotNull @Positive Long sizeBytes,
    @Null(message = "사진별 위치 동의는 받지 않아요. 위치정보 동의로 판단해요.") Object locationConsent) {}
