package com.pawmento.member.application.port.in;

import java.time.Duration;

// state는 응답 본문으로, browserToken은 SOCIAL_LINK 쿠키로만 내보낸다 (#109-R4)
public record SocialLinkStateResult(String state, String browserToken, Duration validFor) {
}
