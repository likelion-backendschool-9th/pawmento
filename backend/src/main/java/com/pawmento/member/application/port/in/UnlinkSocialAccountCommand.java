package com.pawmento.member.application.port.in;

// provider: "google" 같은 경로 값 (#109-R5)
public record UnlinkSocialAccountCommand(Long memberId, String provider) {
}
