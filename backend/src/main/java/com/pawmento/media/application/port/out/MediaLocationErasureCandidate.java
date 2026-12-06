package com.pawmento.media.application.port.out;

/** 전체 철회 대상 조회의 한 행. 서비스가 입력 포트의 Target으로 옮겨 담는다. 좌표·장소명·파일 경로는 담지 않는다. */
public record MediaLocationErasureCandidate(Long assetId, Long uploaderMemberId, long version) {}
