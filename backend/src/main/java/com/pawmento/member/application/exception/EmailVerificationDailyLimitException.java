package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class EmailVerificationDailyLimitException extends StateConflictException {
    public EmailVerificationDailyLimitException() {
        super("인증번호는 하루 5번까지 받을 수 있어요. 내일 다시 요청해 주세요.");
    }
    
}
