package com.pawmento.postcard.application.port.out;

// 토큰의 역할이 아니라 DB의 지금 역할을 본다 (#993-R1)
public interface CheckPostcardAdminPort {
  boolean isAdmin(Long memberId);
}
