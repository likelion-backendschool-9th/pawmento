package com.pawmento.garden.application.port.in;

// excludeType·excludeId는 방금 받은 기억이다. 둘 다 있거나 둘 다 없다(형식은 웹 요청에서 확인한다)
public record GetRandomGardenMemoryQuery(
    Long memberId, Long petId, String excludeType, Long excludeId) {}
