package com.pawmento.community.application.port.in;

import java.util.List;
import java.util.Set;

// 신고(report) 운영 목록이 한 페이지의 대상 글 상태를 한 번에 읽는 입력 포트. 행이 없는 글은 결과에 없다
public interface ListPostStatesUseCase {

	List<PostStateResult> list(Set<Long> postIds);

}
