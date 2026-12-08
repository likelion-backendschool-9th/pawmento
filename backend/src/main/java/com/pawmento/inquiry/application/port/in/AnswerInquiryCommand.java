package com.pawmento.inquiry.application.port.in;

public record AnswerInquiryCommand(Long adminId, Long inquiryId, String answer, long version) {
}
