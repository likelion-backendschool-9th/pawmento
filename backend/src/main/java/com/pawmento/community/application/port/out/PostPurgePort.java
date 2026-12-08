package com.pawmento.community.application.port.out;

import java.util.List;

// 하드 삭제가 글 행을 찾아 잠그고 지운다. 글 지우기(DeletePostUseCase)는 행을 남기는 소프트 삭제라 따로 둔다 (#155-R6)
public interface PostPurgePort {

	// 이미 지운 글도 포함한다. 잠금 순서가 매번 같도록 id 오름차순이다
	List<Long> idsWrittenBy(Long authorId);

	// 글 행을 잠근다. 이미 인증을 통과한 작성자의 수정·삭제가 끝나기를 기다린다. 그 사이 행이 없어졌으면 false다
	boolean lock(Long postId);

	// 이미 지운 댓글도 행까지 지운다
	void deleteCommentsByAuthor(Long authorId);

	// 글 행을 잠근 뒤 부른다. 이미 지운 댓글도 행까지 지운다
	void deleteCommentsByPost(Long postId);

	// 첨부 연결과 댓글, 좋아요를 먼저 지운 뒤 부른다
	void delete(Long postId);

}
