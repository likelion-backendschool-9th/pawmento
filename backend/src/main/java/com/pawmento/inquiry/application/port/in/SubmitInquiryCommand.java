package com.pawmento.inquiry.application.port.in;

public record SubmitInquiryCommand(Long memberId, String category, String title, String content) {
}
