package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S34, #511)에 있다.
// 글은 반려동물에 딸리지 않아 작성자 기준만 있다. 회원 삭제와 묶는 것은 member의 마지막 PR이 한다.
// 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
		"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false"
})
class PostPurgeScenarioTest {

	private static final String SHA = "a".repeat(64);

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SignUpMemberUseCase members;

	@Autowired
	private CreatePostUseCase createPost;

	@Autowired
	private DeletePostUseCase deletePost;

	@Autowired
	private PurgeMemberPostsUseCase purge;

	@Autowired
	private SaveMediaAssetPort saveAssets;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#155-S34 작성자 기준으로 지우면 그 회원의 글이 이미 지운 글까지 모두 없어지고 글 첨부 연결이 풀려 사진은 DELETING이다. 다른 회원의 글은 그대로이고, 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
	void deleteWrittenBy() {
		long writer = member();
		long other = member();
		long photo = image(writer);
		long withPhoto = createPost.create(new CreatePostCommand(writer, "CARE", "산책 사진", "본문", List.of(photo)));
		long alreadyDeleted = createPost.create(new CreatePostCommand(writer, "LIFE", "지운 글", "본문"));
		deletePost.delete(new DeletePostCommand(writer, alreadyDeleted));
		long kept = createPost.create(new CreatePostCommand(other, "CARE", "남는 글", "본문"));

		assertThatThrownBy(() -> purge.deleteWrittenBy(writer)).as("트랜잭션 밖")
			.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(postExists(withPhoto)).isTrue();

		transaction.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

		assertThat(postExists(withPhoto)).as("사진이 있던 글").isFalse();
		assertThat(postExists(alreadyDeleted)).as("이미 지운 글(Q5)").isFalse();
		assertThat(jdbcTemplate.queryForObject("select count(*) from post_attachment where post_id = ?", Long.class,
				withPhoto)).as("글 첨부 연결").isZero();
		assertThat(jdbcTemplate.queryForObject("select status from media_assets where id = ?", String.class, photo))
			.as("첨부 사진").isEqualTo("DELETING");
		assertThat(postExists(kept)).as("다른 회원의 글").isTrue();
	}

	private long member() {
		return members.signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", "글쓴이"))
			.id();
	}

	// 글에 붙일 수 있는 상태(검증을 마치고 임시 파일을 지운 상태)의 이미지를 DB에 만든다
	private long image(long uploader) {
		Instant now = Instant.now().minusSeconds(60);
		MediaAsset asset = MediaAsset.create(uploader, null, "COMMUNITY_POST_ATTACHMENT", "sample.png", "image/png", 10,
				UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(10, SHA), now);
		asset.validated(new VerifiedMedia(UUID.randomUUID().toString(), "image/png", 10, SHA, null, 1, 1, 5L), now);
		asset.temporaryRemoved(now);
		return saveAssets.save(asset).getId();
	}

	private boolean postExists(long postId) {
		return jdbcTemplate.queryForObject("select count(*) from posts where id = ?", Long.class, postId) > 0;
	}

}
