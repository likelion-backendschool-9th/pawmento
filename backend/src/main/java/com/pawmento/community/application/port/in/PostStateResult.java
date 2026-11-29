package com.pawmento.community.application.port.in;

// 지운 글도 행이 남아 있으면 DELETED로 돌려준다. 숨김은 #92에서 HIDDEN으로 더한다
public record PostStateResult(Long postId, State state) {

	public enum State {
		VISIBLE, DELETED
	}

}
