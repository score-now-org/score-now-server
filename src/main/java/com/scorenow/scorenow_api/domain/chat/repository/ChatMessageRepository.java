package com.scorenow.scorenow_api.domain.chat.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.Optional;

import com.scorenow.scorenow_api.domain.chat.entity.ChatMessage;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long>, JpaSpecificationExecutor<ChatMessage> {

    @Override
    @EntityGraph(attributePaths = {"user", "match"})
    Page<ChatMessage> findAll(Specification<ChatMessage> specification, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ChatMessage c where c.id = :id")
    Optional<ChatMessage> findByIdForUpdate(@Param("id") Long id);

	@EntityGraph(attributePaths = "user")
	@Query("""
		select m from ChatMessage m
		where m.match.id = :matchId and m.deletedAt is null and (:cursor is null or m.id < :cursor)
			and (:viewerId is null or not exists (select 1 from UserBlock b where b.blocker.id = :viewerId and b.blocked = m.user))
		order by m.id desc
		""")
	List<ChatMessage> findVisibleMessages(Long matchId, Long viewerId, Long cursor, Pageable pageable);
}
