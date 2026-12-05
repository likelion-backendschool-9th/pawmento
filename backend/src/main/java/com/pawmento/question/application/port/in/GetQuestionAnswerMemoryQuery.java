package com.pawmento.question.application.port.in;

public record GetQuestionAnswerMemoryQuery(Long memberId, Long petId, Long answerId) {}
