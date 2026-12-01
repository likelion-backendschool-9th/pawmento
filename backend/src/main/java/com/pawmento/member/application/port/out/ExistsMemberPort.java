package com.pawmento.member.application.port.out;

public interface ExistsMemberPort {

    boolean existsByEmail(String email);

    // 그 이메일의 회원이 탈퇴 대기 중인가. 이미 있는 이메일일 때 어떤 409를 낼지 고르는 데 쓴다 (#155-S13)
    boolean existsWithdrawnByEmail(String email);

    boolean existsByNicknameAndTag(String nickname, String tag);
}
