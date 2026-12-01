package com.pawmento.pet.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public class PetAccessDeniedException extends PermissionDeniedException {
    public PetAccessDeniedException() {
        super("반려동물 기록 공간에 접근할 권한이 없습니다.");
    }
}
