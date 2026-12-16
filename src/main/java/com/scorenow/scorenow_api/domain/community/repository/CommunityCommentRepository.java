package com.scorenow.scorenow_api.domain.community.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.scorenow.scorenow_api.domain.community.entity.CommunityComment;
import com.scorenow.scorenow_api.domain.community.entity.CommunityCommentStatus;

public interface CommunityCommentRepository extends JpaRepository<CommunityComment, Long> {
	Optional<CommunityComment> findByIdAndStatus(Long id, CommunityCommentStatus status);

	@EntityGraph(attributePaths = "author")
	@Query("""
		select c from CommunityComment c
		where c.post.id = :postId and c.status = :status and (:cursor is null or c.id < :cursor)
			and (:viewerId is null or not exists (select 1 from UserBlock b where b.blocker.id = :viewerId and b.blocked = c.author))
		order by c.id desc
		""")
	List<CommunityComment> findLatestComments(Long postId, CommunityCommentStatus status, Long viewerId,
		Long cursor, Pageable pageable);

	@EntityGraph(attributePaths = "author")
	@Query("""
		select c from CommunityComment c
		where c.post.id = :postId and c.status = :status
			and (:viewerId is null or not exists (select 1 from UserBlock b where b.blocker.id = :viewerId and b.blocked = c.author))
			and (:commentId is null or c.likeCount < :likeCount or (c.likeCount = :likeCount and c.id < :commentId))
		order by c.likeCount desc, c.id desc
		""")
	List<CommunityComment> findRecommendedComments(Long postId, CommunityCommentStatus status, Long viewerId,
		Long likeCount, Long commentId, Pageable pageable);

	@Query("""
		select c.likeCount from CommunityComment c
		where c.id = :commentId and c.status = :status
		""")
	Optional<Long> findLikeCountByIdAndStatus(@Param("commentId") Long commentId,
		@Param("status") CommunityCommentStatus status);

	@Modifying(flushAutomatically = true)
	@Query("""
		update CommunityComment c
		set c.likeCount = c.likeCount + 1
		where c.id = :commentId and c.status = :status
		""")
	int increaseLikeCount(@Param("commentId") Long commentId, @Param("status") CommunityCommentStatus status);

	@Modifying(flushAutomatically = true)
	@Query("""
		update CommunityComment c
		set c.likeCount = case when c.likeCount > 0 then c.likeCount - 1 else 0 end
		where c.id = :commentId and c.status = :status
		""")
	int decreaseLikeCount(@Param("commentId") Long commentId, @Param("status") CommunityCommentStatus status);

	@Query("select c.post.id from CommunityComment c where c.id = :id")
	Optional<Long> findPostIdById(@Param("id") Long id);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update CommunityComment c set c.status = :deleted, c.deletedAt = :now where c.id = :id and c.status = :active")
	int markDeletedIfActive(@Param("id") Long id, @Param("active") CommunityCommentStatus active,
		@Param("deleted") CommunityCommentStatus deleted, @Param("now") LocalDateTime now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update CommunityComment c set c.status = :deleted, c.deletedAt = :now where c.post.id = :postId and c.status <> :deleted")
	int markPostCommentsDeleted(@Param("postId") Long postId, @Param("deleted") CommunityCommentStatus deleted, @Param("now") LocalDateTime now);
}
