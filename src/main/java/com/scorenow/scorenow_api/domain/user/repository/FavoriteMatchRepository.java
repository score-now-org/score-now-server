package com.scorenow.scorenow_api.domain.user.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.user.entity.FavoriteMatch;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;

public interface FavoriteMatchRepository extends JpaRepository<FavoriteMatch, Long> {

	// 일반 앱 목록과 동일하게 공개된 경기 중 리그·종목·양 팀을 표시할 수 있는 경기만 사용한다.
	String VISIBLE = " m.isActive = true and m.startAt is not null and m.statusCode in :statuses ";

	@Query("""
		select m from Match m join fetch m.homeTeam join fetch m.awayTeam join m.league join m.sport
		where m.id = :matchId and
		""" + VISIBLE)
	Optional<Match> findVisibleMatch(Long matchId, List<MatchStatus> statuses);

	boolean existsByUser_IdAndMatch_Id(Long userId, Long matchId);

	@Modifying
	@Query("delete from FavoriteMatch f where f.user.id = :userId and f.match.id = :matchId")
	void remove(Long userId, Long matchId);

	@Query("""
		select f from FavoriteMatch f join fetch f.match m
		join fetch m.sport s join fetch m.league join fetch m.homeTeam join fetch m.awayTeam
		where f.user.id = :userId and (:cursor is null or f.id < :cursor)
		and (:start is null or m.startAt >= :start) and (:end is null or m.startAt < :end)
		and (:sportCode is null or s.sportCode = :sportCode) and
		""" + VISIBLE + "order by f.id desc")
	List<FavoriteMatch> findFavorites(Long userId, Long cursor, LocalDateTime start, LocalDateTime end,
		SportCode sportCode, List<MatchStatus> statuses, Pageable pageable);

	@Query("""
		select m.id from FavoriteMatch f join f.match m
		join m.sport join m.league join m.homeTeam join m.awayTeam
		where f.user.id = :userId and m.id in :matchIds and
		""" + VISIBLE + "order by f.id desc")
	List<Long> findSelectedIds(Long userId, List<Long> matchIds, List<MatchStatus> statuses);

	@Query("""
		select t.token from FavoriteMatch f join f.user u join f.match m join UserFcmToken t on t.user = u
		where m.id = :matchId and m.isActive = true and u.status = :status
		and (:cursor is null or t.token > :cursor)
		order by t.token
		""")
	List<String> findRecipientTokens(Long matchId, UserStatus status, String cursor, Pageable pageable);
}
