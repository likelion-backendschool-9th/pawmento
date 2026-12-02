package com.pawmento.community.application.port.out;

import java.util.Collection;
import java.util.Map;

// 글 작성자의 표시 정보를 읽는다. 한 페이지의 작성자를 한 번에 묻는다 (#361-S3, #361-S18)
public interface LoadPostAuthorsPort {

	// 받은 id마다 하나씩 돌려준다. 탈퇴 대기이거나 지워진 회원은 PostAuthor.WITHDRAWN이다
	Map<Long, PostAuthor> loadAuthors(Collection<Long> authorIds);

	record PostAuthor(String nickname, String tag) {

		// 탈퇴한 작성자. 태그가 없으면 화면은 작성자 링크를 걸지 않는다 (#361-S18)
		public static final PostAuthor WITHDRAWN = new PostAuthor("탈퇴한 회원입니다", null);

	}

}
