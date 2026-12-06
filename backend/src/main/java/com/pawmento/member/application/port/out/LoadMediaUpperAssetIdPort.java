package com.pawmento.member.application.port.out;

// 전체 철회를 받을 때 사진 파기 상한을 읽는다. 그 회원이 올린 다이어리 사진 id의 최댓값이고, 없으면 0이다 (#775)
public interface LoadMediaUpperAssetIdPort {

	long upperAssetId(Long memberId);
}
