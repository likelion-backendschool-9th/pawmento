package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.community.application.port.in.CreateCommentCommand;
import com.pawmento.community.application.port.in.CreateCommentUseCase;
import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.community.application.port.in.GetPostQuery;
import com.pawmento.community.application.port.in.GetPostUseCase;
import com.pawmento.community.application.port.in.PostBookmarkUseCase;
import com.pawmento.community.application.port.in.PostLikeUseCase;
import com.pawmento.community.application.port.in.PurgeMemberPostsUseCase;
import com.pawmento.community.application.port.in.RegisterPostViewUseCase;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.in.WithdrawMemberCommand;
import com.pawmento.member.application.port.in.WithdrawMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S34, #511)에 있다.
// 글은 반려동물에 딸리지 않아 작성자 기준만 있다. 회원 삭제와 묶는 것은 member의 마지막 PR이 한다.
// 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다
@PawmentoSpringTest
class PostPurgeScenarioTest {

	private static final String SHA = "a".repeat(64);
	private static final String PASSWORD = "Password123!";

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SignUpMemberUseCase members;

	@Autowired
	private PetRegistrationPhotos pets;

	@Autowired
	private CreatePostUseCase createPost;

	@Autowired
	private CreateCommentUseCase createComment;

	@Autowired
	private DeletePostUseCase deletePost;

	@Autowired
	private EditPostUseCase editPost;

	@Autowired
	private PurgeMemberPostsUseCase purge;

	@Autowired
	private SaveMediaAssetPort saveAssets;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired private PostLikeUseCase likes;
	@Autowired private PostBookmarkUseCase bookmarks;
	@Autowired private RegisterPostViewUseCase views;
	@Autowired private GetPostUseCase getPost;
	@Autowired private WithdrawMemberUseCase withdraw;
	@Autowired private HardDeleteWithdrawnMembersUseCase hardDelete;
	@Autowired private TestClock clock;

	@Test
	@DisplayName("#155-S34 작성자 기준으로 지우면 이미 지운 글과 그 댓글까지 없어지고 첨부 참조가 풀린다. 다른 회원의 글은 남고 하드 삭제 트랜잭션 밖에서는 호출할 수 없다")
	void deleteWrittenBy() {
		long writer = memberWithPet();
		long other = memberWithPet();
		long photo = image(writer);
		long withPhoto = createPost.create(new CreatePostCommand(writer, "CARE", "산책 사진", "본문", List.of(photo)));
		long alreadyDeleted = createPost.create(new CreatePostCommand(writer, "LIFE", "지운 글", "본문"));
		long commentOnDeletedPost = createComment.create(new CreateCommentCommand(other, alreadyDeleted, "먼저 달린 댓글"));
		deletePost.delete(new DeletePostCommand(writer, alreadyDeleted));
		long kept = createPost.create(new CreatePostCommand(other, "CARE", "남는 글", "본문"));

		assertThatThrownBy(() -> purge.deleteWrittenBy(writer)).as("트랜잭션 밖")
			.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(postExists(withPhoto)).isTrue();

		transaction.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

		assertThat(postExists(withPhoto)).as("사진이 있던 글").isFalse();
		assertThat(postExists(alreadyDeleted)).as("이미 지운 글(Q5)").isFalse();
		assertThat(jdbcTemplate.queryForObject("select count(*) from comments where id = ?", Long.class,
			commentOnDeletedPost)).as("이미 지운 글의 댓글").isZero();
		assertThat(jdbcTemplate.queryForObject("select count(*) from post_attachment where post_id = ?", Long.class,
				withPhoto)).as("글 첨부 연결").isZero();
		assertThat(jdbcTemplate.queryForObject("select status from media_assets where id = ?", String.class, photo))
			.as("첨부 사진").isEqualTo("DELETING");
		assertThat(postExists(kept)).as("다른 회원의 글").isTrue();
	}

	@Test
	@DisplayName("#364-S8 탈퇴 보관 중에는 반응이 남고 하드 삭제하면 누른 반응과 작성한 글의 반응이 지워진다")
	void removesReactionsGivenAndReceivedOnlyAtHardDelete() {
		Instant now = Instant.parse("2025-01-01T00:00:00Z");
		clock.setInstant(now);
		long writer = memberWithPet();
		long other = memberWithPet();
		long removed = createPost.create(new CreatePostCommand(writer, "LIFE", "탈퇴할 회원의 글", "본문"));
		long kept = createPost.create(new CreatePostCommand(other, "LIFE", "남는 글", "본문"));
		GetPostQuery keptPost = new GetPostQuery(other, kept);
		try {
			likes.like(writer, kept);
			likes.like(other, removed);
			likes.like(other, kept);
			bookmarks.bookmark(writer, kept);
			bookmarks.bookmark(other, removed);
			bookmarks.bookmark(other, kept);
			views.register(writer, kept);
			views.register(other, removed);
			views.register(other, kept);
			withdraw.withdraw(new WithdrawMemberCommand(writer, writer, PASSWORD, null, List.of()));

			clock.setInstant(now.plus(29, ChronoUnit.DAYS));
			hardDelete.deleteExpired();
			assertThat(postExists(removed)).isTrue();
			assertThat(reactionRowsForPurge("post_likes", writer, removed)).isEqualTo(2);
			assertThat(reactionRowsForPurge("post_bookmarks", writer, removed)).isEqualTo(2);
			var retained = getPost.get(keptPost);
			assertThat(retained.likeCount()).isEqualTo(2L);
			assertThat(retained.bookmarkCount()).isEqualTo(2L);

			clock.setInstant(now.plus(30, ChronoUnit.DAYS));
			hardDelete.deleteExpired();
			assertThat(jdbcTemplate.queryForObject("select count(*) from member where id = ?", Long.class, writer)).isZero();
			assertThat(postExists(removed)).isFalse();
			assertThat(reactionRowsForPurge("post_likes", writer, removed)).isZero();
			assertThat(reactionRowsForPurge("post_bookmarks", writer, removed)).isZero();
			assertThat(reactionRowsForPurge("post_view_times", writer, removed)).isZero();
			assertThat(jdbcTemplate.queryForList("select member_id from post_view_times where post_id = ?",
				Long.class, kept)).containsExactly(other);
			assertThat(jdbcTemplate.queryForList("select view_count from post_view_counts where post_id = ?",
				Long.class, removed)).isEmpty();
			assertThat(jdbcTemplate.queryForObject("select view_count from post_view_counts where post_id = ?",
				Long.class, kept)).isEqualTo(2L);
			var remaining = getPost.get(keptPost);
			assertThat(remaining.likeCount()).isEqualTo(1L);
			assertThat(remaining.bookmarkCount()).isEqualTo(1L);
			assertThat(remaining.bookmarked()).isTrue();
		}
		finally {
			jdbcTemplate.update("delete from post_likes where post_id in (?, ?)", kept, removed);
			jdbcTemplate.update("delete from post_bookmarks where post_id in (?, ?)", kept, removed);
			jdbcTemplate.update("delete from post_view_times where post_id in (?, ?)", kept, removed);
			jdbcTemplate.update("delete from post_view_counts where post_id in (?, ?)", kept, removed);
		}
	}

	@Test
	@DisplayName("#364-S8 [이관] 회원이나 글을 직접 지우면 DB가 연관된 좋아요와 북마크만 지운다")
	void cascadesReactionsWhenMemberOrPostIsDeletedDirectly() {
		transaction.executeWithoutResult(status -> {
			status.setRollbackOnly();
			long reader = insertMemberWithoutPet();
			long author = insertMemberWithoutPet();
			long removed = insertPostWithoutCommentsOrAttachments(author);
			long kept = insertPostWithoutCommentsOrAttachments(author);
			List<String> tables = List.of("post_likes", "post_bookmarks");
			for (String table : tables) {
				jdbcTemplate.update("insert into " + table + " (post_id, member_id) values (?, ?), (?, ?), (?, ?)",
					kept, reader, removed, author, kept, author);
			}

			assertThat(jdbcTemplate.update("delete from member where id = ?", reader)).isEqualTo(1);
			for (String table : tables) {
				assertThat(reactionMemberIds(table, kept)).as("%s의 남는 글", table).containsExactly(author);
				assertThat(reactionMemberIds(table, removed)).as("%s의 지우기 전 글", table).containsExactly(author);
			}

			assertThat(jdbcTemplate.update("delete from posts where id = ?", removed)).isEqualTo(1);
			for (String table : tables) {
				assertThat(reactionMemberIds(table, removed)).as("%s의 지운 글", table).isEmpty();
				assertThat(reactionMemberIds(table, kept)).as("%s의 남는 글", table).containsExactly(author);
			}
		});
	}

	@Test
	@DisplayName("#155-S34 [동시성] 작성자가 글 사진을 바꾸는 중에 하드 삭제가 시작되면 수정이 끝나기를 기다린 뒤 지워, 새로 붙인 사진까지 참조가 풀려 DELETING이다")
	void waitsForEditInFlight() throws Exception {
		long writer = memberWithPet();
		long oldPhoto = image(writer);
		long newPhoto = image(writer);
		long post = createPost.create(new CreatePostCommand(writer, "CARE", "산책 사진", "본문", List.of(oldPhoto)));
		CountDownLatch edited = new CountDownLatch(1);
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			// 글 수정은 글 행을 저장(flush)한 뒤 첨부를 바꾼다. 커밋 전에 기다려 글 행 잠금을 쥔 채로 둔다
			Future<?> edit = executor.submit(() -> transaction.executeWithoutResult(status -> {
				editPost.edit(new EditPostCommand(writer, post, "CARE", "산책 사진", "본문", List.of(newPhoto)));
				edited.countDown();
				sleep(500);
			}));
			assertThat(edited.await(10, TimeUnit.SECONDS)).as("수정이 첨부까지 바꿈").isTrue();

			transaction.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

			edit.get(10, TimeUnit.SECONDS);
		}
		finally {
			executor.shutdownNow();
		}

		assertThat(postExists(post)).as("글").isFalse();
		assertThat(jdbcTemplate.queryForObject("select count(*) from post_attachment where post_id = ?", Long.class,
				post)).as("글 첨부 연결").isZero();
		assertThat(status(newPhoto)).as("수정이 새로 붙인 사진").isEqualTo("DELETING");
		assertThat(status(oldPhoto)).as("수정이 뗀 사진").isEqualTo("DELETING");
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private String status(long assetId) {
		return jdbcTemplate.queryForObject("select status from media_assets where id = ?", String.class, assetId);
	}

	private long memberWithPet() {
		long memberId = members.signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", PASSWORD, "글쓴이"))
			.id();
		pets.createReadyPet(memberId, "콩이", "DOG", null);
		return memberId;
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

	private long reactionRowsForPurge(String table, long memberId, long postId) {
		return jdbcTemplate.queryForObject("select count(*) from " + table + " where member_id = ? or post_id = ?",
			Long.class, memberId, postId);
	}

	private long insertMemberWithoutPet() {
		String unique = UUID.randomUUID().toString();
		return jdbcTemplate.queryForObject("""
			insert into member (email, nickname, tag, role, created_at)
			values (?, ?, '0001', 'USER', now())
			returning id
			""", Long.class, unique + "@test.example", "반응" + unique.substring(0, 8));
	}

	private long insertPostWithoutCommentsOrAttachments(long authorId) {
		return jdbcTemplate.queryForObject("""
			insert into posts (author_id, category_id, title, body, created_at, updated_at, version)
			select ?, id, '제목', '본문', now(), now(), 0 from post_categories where code = 'LIFE'
			returning id
			""", Long.class, authorId);
	}

	private List<Long> reactionMemberIds(String table, long postId) {
		return jdbcTemplate.queryForList("select member_id from " + table + " where post_id = ?", Long.class, postId);
	}

}
