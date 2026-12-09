package com.pawmento.notice.adapter.out.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface NoticeJpaRepository extends JpaRepository<NoticeJpaEntity, Long> {

	@Query("select n from NoticeJpaEntity n order by n.createdAt desc, n.id desc")
	List<NoticeJpaEntity> newest(Limit limit);

	@Query("""
			select n from NoticeJpaEntity n
			where n.createdAt < :createdAt or (n.createdAt = :createdAt and n.id < :id)
			order by n.createdAt desc, n.id desc
			""")
	List<NoticeJpaEntity> olderThan(@Param("createdAt") Instant createdAt, @Param("id") Long id, Limit limit);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update NoticeJpaEntity n
			set n.title = :title, n.body = :body, n.updatedBy = :updatedBy, n.updatedAt = :updatedAt,
			  n.version = n.version + 1
			where n.id = :id and n.version = :expectedVersion
			""")
	int edit(@Param("id") Long id, @Param("expectedVersion") long expectedVersion, @Param("title") String title,
			@Param("body") String body, @Param("updatedBy") Long updatedBy, @Param("updatedAt") Instant updatedAt);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from NoticeJpaEntity n where n.id = :id and n.version = :expectedVersion")
	int deleteIfVersion(@Param("id") Long id, @Param("expectedVersion") long expectedVersion);
}
