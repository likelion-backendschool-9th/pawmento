package com.pawmento.community.application.port.in;

// 행이 남아 있는 글의 상태와 현재 버전을 돌려준다. 지운 글의 상태는 DELETED다
public record PostStateResult(Long postId, State state, Long version) {

	public enum State {
		VISIBLE, HIDDEN, DELETED
	}

}
