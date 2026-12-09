package com.pawmento.media.domain;

public enum MediaPurpose {
  DIARY_ATTACHMENT,
  QUESTION_ANSWER_ATTACHMENT,
  PET_PROFILE,
  // 커뮤니티 글 이미지. 반려동물에 묶지 않아 petId가 없고, 업로더만 쓸 수 있다 (#361-S8)
  COMMUNITY_POST_ATTACHMENT,
  // 피드의 회원 프로필·커버 사진. 커뮤니티 글 이미지처럼 petId가 없고 업로더만 쓸 수 있다 (#1096)
  MEMBER_PROFILE;

  boolean acceptsPetId(Long petId) {
    return switch (this) {
      case PET_PROFILE -> petId == null || petId > 0;
      case COMMUNITY_POST_ATTACHMENT, MEMBER_PROFILE -> petId == null;
      case DIARY_ATTACHMENT, QUESTION_ANSWER_ATTACHMENT -> petId != null && petId > 0;
    };
  }
}
