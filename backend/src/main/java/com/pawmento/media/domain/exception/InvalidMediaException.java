package com.pawmento.media.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

public class InvalidMediaException extends RuleViolationException {
  public enum Reason {
    IDENTITY_REQUIRED("회원과 반려동물 정보가 필요합니다."),
    INVALID_FILENAME("올바른 파일 이름을 입력해 주세요."),
    EMPTY_FILE("비어 있는 파일은 업로드할 수 없어요."),
    INVALID_PURPOSE("첨부 용도를 확인해 주세요."),
    // 커뮤니티 이미지는 반려동물에 묶지 않는다 (#361-S9)
    PET_NOT_ALLOWED("커뮤니티 이미지에는 반려동물을 지정할 수 없어요."),
    INVALID_STORAGE_KEY("파일 저장 키가 올바르지 않아요."),
    INVALID_LOCATION_TARGET("위치 동의는 새 다이어리 사진에만 사용할 수 있어요."),
    INVALID_LOCATION_POLICY("사진 위치 사용 동의의 정책 버전을 확인해 주세요."),
    SIZE_MISMATCH("요청한 크기와 실제 파일 크기가 달라요.");
    private final String message;

    Reason(String message) {
      this.message = message;
    }
  }

  public InvalidMediaException(Reason reason) {
    super(reason.message);
  }
}
