package com.pawmento.community;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

abstract class PostReactionFixtures {

	static final String POSTS = "/api/v1/posts";
	static final String DETAIL = POSTS + "/{postId}";
	static final String LIKE = DETAIL + "/like";
	static final String BOOKMARK = DETAIL + "/bookmark";
	static final String LIKED = POSTS + "/liked";
	static final String BOOKMARKED = POSTS + "/bookmarked";
	private static final String PASSWORD = "correct-password";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired private CreatePostUseCase createPost;
	@Autowired private SignUpMemberUseCase signUp;
	@Autowired private SignUpTokens signUpTokens;
	@Autowired private PetRegistrationPhotos pets;

	private final List<Long> postIds = new ArrayList<>();

	@AfterEach
	void clearFixtureReactions() {
		for (Long postId : postIds) {
			jdbc.update("delete from post_likes where post_id = ?", postId);
			jdbc.update("delete from post_bookmarks where post_id = ?", postId);
		}
	}

	Member loginWithPet() throws Exception {
		return login(true);
	}

	Member loginWithoutPet() throws Exception {
		return login(false);
	}

	private Member login(boolean withPet) throws Exception {
		String email = UUID.randomUUID() + "@test.example";
		long id = signUp.signUp(signUpTokens.command(email, PASSWORD, "보호자")).id();
		if (withPet) {
			pets.createReadyPet(id, "콩이", "DOG", null);
		}
		var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"%s"}
				""".formatted(email, PASSWORD)))
			.andExpect(status().isOk()).andReturn();
		return new Member(id, login.getResponse().getCookie(AccessTokenCookie.NAME));
	}

	long lifePost(Member author) {
		long id = createPost.create(new CreatePostCommand(author.id(), "LIFE", "제목", "본문"));
		postIds.add(id);
		return id;
	}

	long likeRows(long postId) {
		return jdbc.queryForObject("select count(*) from post_likes where post_id = ?", Long.class, postId);
	}

	long bookmarkRows(long postId) {
		return jdbc.queryForObject("select count(*) from post_bookmarks where post_id = ?", Long.class, postId);
	}

	long version(long postId) {
		return jdbc.queryForObject("select version from posts where id = ?", Long.class, postId);
	}

	record Member(long id, Cookie cookie) {
	}

}
