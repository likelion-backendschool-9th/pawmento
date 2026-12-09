package com.pawmento.community.adapter.out.member;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.LoadPostAuthorsPort;
import com.pawmento.member.application.port.in.FindWithdrawnMembersQuery;
import com.pawmento.member.application.port.in.FindWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoUseCase;
import com.pawmento.member.application.port.in.ListMemberProfilesQuery;
import com.pawmento.member.application.port.in.ListMemberProfilesUseCase;
import com.pawmento.member.application.port.in.MemberProfileResult;

import lombok.RequiredArgsConstructor;

// member의 입력 포트로 작성자 닉네임·태그·사진과 탈퇴 여부를 읽는다 (#361-S3, #361-S18, #1091-S10).
@Component
@RequiredArgsConstructor
class PostAuthorAdapter implements LoadPostAuthorsPort {

	private final ListMemberProfilesUseCase listMemberProfiles;
	private final FindWithdrawnMembersUseCase findWithdrawnMembers;
	private final GetFeedProfilePhotoUseCase feedProfilePhotos;

	@Override
	public Map<Long, PostAuthor> loadAuthors(Collection<Long> authorIds) {
		return loadAuthors(authorIds, false);
	}

	@Override
	public Map<Long, PostAuthor> loadAuthorsWithAvatars(Collection<Long> authorIds) {
		return loadAuthors(authorIds, true);
	}

	private Map<Long, PostAuthor> loadAuthors(Collection<Long> authorIds, boolean includeAvatars) {
		List<Long> ids = authorIds.stream().distinct().toList();
		if (ids.isEmpty()) {
			return Map.of();
		}
		Map<Long, PostAuthor> authors = new HashMap<>();
		Map<Long, String> avatarUrls = includeAvatars ? feedProfilePhotos.listAvatarUrls(ids) : Map.of();
		for (MemberProfileResult profile : listMemberProfiles.list(new ListMemberProfilesQuery(ids))) {
			authors.put(profile.memberId(),
					new PostAuthor(profile.nickname(), profile.tag(), avatarUrls.get(profile.memberId())));
		}
		// 탈퇴 대기 회원은 위에서 원래 이름으로 들어왔으므로 덮어쓰고, 지워진 회원은 여기서 처음 들어간다
		for (Long id : findWithdrawnMembers.find(new FindWithdrawnMembersQuery(ids))) {
			authors.put(id, PostAuthor.WITHDRAWN);
		}
		return authors;
	}

}
