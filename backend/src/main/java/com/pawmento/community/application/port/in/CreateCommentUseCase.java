package com.pawmento.community.application.port.in;

public interface CreateCommentUseCase {

	// 만든 댓글의 id를 돌려준다
	Long create(CreateCommentCommand command);

}
