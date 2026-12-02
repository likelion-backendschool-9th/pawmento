package com.pawmento.media.domain;

public enum MediaPurpose {
  DIARY_ATTACHMENT,
  QUESTION_ANSWER_ATTACHMENT,
  PET_PROFILE,
  // 커뮤니티 글 이미지. 반려동물에 묶지 않아 petId가 없고, 업로더만 쓸 수 있다 (#361-S8)
  COMMUNITY_POST_ATTACHMENT;

  // 반려동물에 묶이는 용도인가. 커뮤니티 용도만 아니다 (#361-S9)
  public boolean belongsToPet() {
    return this != COMMUNITY_POST_ATTACHMENT;
  }
}
