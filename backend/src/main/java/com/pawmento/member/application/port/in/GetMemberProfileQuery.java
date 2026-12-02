package com.pawmento.member.application.port.in;

// 닉네임과 태그로 다른 회원의 공개 프로필을 찾는다 (#361-S1)
public record GetMemberProfileQuery(String nickname, String tag) {

}
