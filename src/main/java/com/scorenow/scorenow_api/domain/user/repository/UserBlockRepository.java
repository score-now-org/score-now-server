package com.scorenow.scorenow_api.domain.user.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.scorenow.scorenow_api.domain.user.entity.UserBlock;

public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {

	boolean existsByBlocker_IdAndBlocked_Id(Long blockerId, Long blockedId);

	@Modifying
	@Query("delete from UserBlock b where b.blocker.id = :blockerId and b.blocked.id = :blockedId")
	void unblock(Long blockerId, Long blockedId);

	@Query("""
		select b from UserBlock b join fetch b.blocked
		where b.blocker.id = :blockerId and (:cursor is null or b.id < :cursor)
		order by b.id desc
		""")
	List<UserBlock> findBlocks(Long blockerId, Long cursor, Pageable pageable);

	@Query("select b.blocker.id from UserBlock b where b.blocked.id = :senderId")
	List<Long> findBlockerIds(Long senderId);
}
