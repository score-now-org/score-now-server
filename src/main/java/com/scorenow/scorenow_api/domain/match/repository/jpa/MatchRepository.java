package com.scorenow.scorenow_api.domain.match.repository.jpa;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.scorenow.scorenow_api.domain.match.dto.MatchCandidate;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.scorenow.scorenow_api.domain.match.dto.InplayScanDto;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;

public interface MatchRepository extends JpaRepository<Match, Long>, MatchRepositoryCustom {

    List<Match> findByStatusCode(MatchStatus statusCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Match m where m.id = :matchId")
    Optional<Match> findByIdForUpdate(@Param("matchId") Long matchId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Match> findForUpdateByDataOriginAndApiMatchId(DataOrigin dataOrigin, String apiMatchId);

    @Query("""
            select m
            from Match m
            left join fetch m.sport
            where m.id = :matchId
            """)
    Optional<Match> findByIdWithSport(@Param("matchId") Long matchId);

    @Query("""
            select m.id
            from Match m
            join m.sport s
            where m.dataOrigin = :dataOrigin
              and m.statusCode = :status
              and m.isActive = true
              and m.isManual = false
              and m.apiMatchId is not null
              and trim(m.apiMatchId) <> ''
              and s.sportCode in :sportCodes
              and m.startAt > :startExclusive
              and m.startAt <= :endInclusive
            order by m.startAt asc, m.id asc
            """)
    List<Long> findPrematchOddsCollectionTargetIds(
            @Param("dataOrigin") DataOrigin dataOrigin,
            @Param("status") MatchStatus status,
            @Param("sportCodes") Collection<SportCode> sportCodes,
            @Param("startExclusive") LocalDateTime startExclusive,
            @Param("endInclusive") LocalDateTime endInclusive
    );

    @Query("""
            	select new com.scorenow.scorenow_api.domain.match.dto.InplayScanDto(
            		m.id,
            		m.apiMatchId,
            		m.sportId,
            		h.id,
            		h.eName,
            		hem.apiTeamId,
            		a.id,
            		a.eName,
            		aem.apiTeamId
            	)
            	from Match m
            	join Team h on h.id = m.homeId
            	join Team a on a.id = m.awayId
            	join TeamExternalMapping hem
            		on hem.internalTeamId = h.id
            		and hem.provider = m.dataOrigin
            	join TeamExternalMapping aem
            		on aem.internalTeamId = a.id
            		and aem.provider = m.dataOrigin
            	where m.statusCode = :status
            	  and m.isActive = true
            """)
    List<InplayScanDto> findInplayMatchDtos(@Param("status") MatchStatus status);

    boolean existsByIdAndStatusCode(Long id, MatchStatus statusCode);

    @Query("""
            	select m
            	from Match m
            	where m.dataOrigin = :dataOrigin
            	  and m.apiMatchId = :apiMatchId
                  and m.isManual = false
            """)
    Optional<Match> findByExternalInfo(
            @Param("dataOrigin") DataOrigin dataOrigin,
            @Param("apiMatchId") String apiMatchId
    );

    @Query("""
            	 select new com.scorenow.scorenow_api.domain.match.dto.MatchCandidate(
            		m.id,
            		m.sportId,
            		m.dataOrigin,
            		m.apiMatchId,
            		sem.apiSportId,
                    m.startAt
            	)
            	  from Match m
            	  join SportExternalMapping sem
            		on sem.internalSportId = m.sportId
            	  where m.statusCode = :matchStatus
            		and m.startAt between :startAt and :targetTime
            		and m.isManual = false
            """)
    List<MatchCandidate> findMatchesStartingWithin(MatchStatus matchStatus, LocalDateTime startAt, LocalDateTime targetTime);

    List<Match> findByStatusCodeAndIsManualFalse(MatchStatus matchStatus);

    @Query("""
            select m from Match m
            where m.dataOrigin = :origin and m.isManual = false and m.isActive = true
              and m.apiMatchId is not null and trim(m.apiMatchId) <> ''
              and m.leagueId in :leagueIds and m.statusCode in :statuses
              and m.startAt >= :from and m.startAt <= :through
            order by m.startAt, m.id
            """)
    List<Match> findViewReviewTargets(
            @Param("origin") DataOrigin origin,
            @Param("leagueIds") Collection<Long> leagueIds,
            @Param("statuses") Collection<MatchStatus> statuses,
            @Param("from") LocalDateTime from,
            @Param("through") LocalDateTime through
    );

    @Query("""
            select distinct m
            from Match m
            join fetch m.league
            join fetch m.homeTeam
            join fetch m.awayTeam
            join fetch m.sport s
            where m.isActive = true
              and m.startAt >= :startAt
              and m.startAt < :endAt
              and (:sportCode is null or s.sportCode = :sportCode)
              and (:leagueId is null or m.leagueId = :leagueId)
              and m.statusCode in :statuses
            order by
              case
                when m.statusCode in :inPlayStatuses then 0
                when m.statusCode in :scheduledStatuses then 1
                when m.statusCode in :endedStatuses then 2
                else 3
              end asc,
              m.startAt asc,
              m.id asc
            """)
    List<Match> findAppMatches(
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("sportCode") SportCode sportCode,
            @Param("leagueId") Long leagueId,
            @Param("statuses") List<MatchStatus> statuses,
            @Param("inPlayStatuses") List<MatchStatus> inPlayStatuses,
            @Param("scheduledStatuses") List<MatchStatus> scheduledStatuses,
            @Param("endedStatuses") List<MatchStatus> endedStatuses
    );

    @Query("""
            select m
            from Match m
            join fetch m.league l
            join fetch m.sport s
            join fetch m.homeTeam ht
            join fetch m.awayTeam at
            where m.startAt >= :start and m.startAt < :endExclusive
              and m.isActive = true
            order by m.startAt asc, m.id asc
            """)
    List<Match> findMatchesByDateRange(LocalDateTime start, LocalDateTime endExclusive);

    @Query("""
            select m
            from Match m
            where m.id in :matchIds
            order by m.startAt asc, m.id asc
            """)
    List<Match> findAllByIdsOrderByStartAt(@Param("matchIds") Collection<Long> matchIds);

}
