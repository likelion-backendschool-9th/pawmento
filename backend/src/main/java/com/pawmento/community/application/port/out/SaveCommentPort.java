package com.pawmento.community.application.port.out;

import com.pawmento.community.domain.Comment;

public interface SaveCommentPort {

	// 새 댓글을 저장하고 id를 돌려준다
	Long save(Comment comment);

}
