package com.pawmento.garden.domain;

// 무작위로 고를 후보 하나. 다이어리면 다이어리 ID, 질문 답변이면 답변 ID다
public record GardenMemoryCandidate(GardenMemoryType type, Long id) {}
