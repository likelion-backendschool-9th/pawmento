package com.pawmento.member.application.port.out;

import java.time.Instant;

import com.pawmento.member.domain.VerificationPurpose;

// 비밀번호 바꾸기에 토큰을 쓴다. 가입(UseEmailVerificationTokenPort)과 달리 인증 줄은 남기고 토큰만 비운다 (#280-S10)
public interface SpendEmailVerificationTokenPort {

    // 바꾸기 트랜잭션 안에서만 부른다. 바꾸기가 롤백되면 토큰도 되살아난다
    boolean spend(String email, VerificationPurpose purpose, String tokenHash, Instant now);

}