package com.pawmento.community.application.port.out;

import com.pawmento.community.domain.Post;

public interface HidePostPort {

	// 공개 글을 읽었을 때의 버전으로 숨김을 저장한다.
	void hide(Post post);

}
