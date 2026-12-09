package com.pawmento.notice.application.port.in;

public record EditNoticeCommand(Long adminId, Long noticeId, String title, String body, long version) {
}
