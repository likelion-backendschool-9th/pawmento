package com.pawmento.member.application.port.out;

public interface ChangePasswordPort {
    boolean changePassword(Long memberId, String passwordHash);
}
