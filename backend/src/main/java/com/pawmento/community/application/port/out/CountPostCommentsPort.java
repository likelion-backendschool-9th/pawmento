package com.pawmento.community.application.port.out;

import java.util.Collection;
import java.util.Map;

public interface CountPostCommentsPort {

	// 지운 댓글과 지운 글의 댓글은 세지 않는다. 집계에 없는 글 id는 0, 빈 입력에는 빈 맵을 돌려준다
	Map<Long, Long> countByPostIds(Collection<Long> postIds);

}
