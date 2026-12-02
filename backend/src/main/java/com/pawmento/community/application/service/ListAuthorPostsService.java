package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.ListAuthorPostsQuery;
import com.pawmento.community.application.port.in.ListAuthorPostsUseCase;
import com.pawmento.community.application.port.in.PostPageResult;
import com.pawmento.community.application.port.in.PostSummaryResult;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.domain.Post;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListAuthorPostsService implements ListAuthorPostsUseCase {

	private final LoadPostPort loadPostPort;

	@Override
	@Transactional(readOnly = true)
	public PostPageResult list(ListAuthorPostsQuery query) {
		int size = query.size();

		// 하나 더 읽어서 다음 페이지가 있는지 본다
		List<Post> found = loadPostPort.findPageByAuthor(query.authorId(), query.cursor(), size + 1);
		boolean hasNext = found.size() > size;
		List<Post> page = hasNext ? found.subList(0, size) : found;
		Long nextCursor = hasNext ? page.get(page.size() - 1).getId() : null;

		// 개수는 첫 페이지에서만 센다. 다음 페이지마다 count 쿼리가 더 돌지 않게 한다
		Long totalCount = query.cursor() == null ? loadPostPort.countByAuthor(query.authorId()) : null;
		return new PostPageResult(page.stream().map(PostSummaryResult::from).toList(), nextCursor, totalCount);
	}
}
