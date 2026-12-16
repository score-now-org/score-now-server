package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.league.service.standings.TeamStandingLookupService;
import com.scorenow.scorenow_api.domain.league.service.standings.model.LeagueTeamKey;
import com.scorenow.scorenow_api.domain.league.service.standings.model.TeamStandingSummary;
import com.scorenow.scorenow_api.domain.match.document.MatchCommentaryDocument;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.dto.response.*;
import com.scorenow.scorenow_api.domain.match.entity.FeaturedMatch;
import com.scorenow.scorenow_api.domain.match.entity.FeaturedMatchType;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.model.MatchAppStatusGroup;
import com.scorenow.scorenow_api.domain.match.repository.MatchCommentaryRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.FeaturedMatchRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.appresponse.MatchAppSportResponseMapperRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.odds.dto.response.MatchOddsCategoryResponse;
import com.scorenow.scorenow_api.domain.odds.service.MatchOddsAppQueryService;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.stadium.entity.Stadium;
import com.scorenow.scorenow_api.domain.stadium.repository.StadiumRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.scorenow.scorenow_api.domain.match.constant.MatchConstants.SEOUL_TIME_ZONE;
import static java.util.stream.Collectors.toMap;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MatchAppQueryService {

    private static final Comparator<Match> REGULAR_MATCH_ORDER = Comparator
            .comparingInt((Match match) -> MatchAppStatusGroup.from(match.getStatusCode()).getPriority())
            .thenComparing(Match::getStartAt)
            .thenComparingInt(match -> match.getLeague() != null ? match.getLeague().getLeagueDisplayPriority() : League.DEFAULT_LEAGUE_DISPLAY_PRIORITY)
            .thenComparing(Match::getId);

    private final MatchStatusDisplayResolver matchStatusDisplayResolver;
    private final MatchAppSportResponseMapperRegistry matchAppSportResponseMapperRegistry;

    private final TeamStandingLookupService teamStandingLookupService;
    private final MatchOddsAppQueryService matchOddsAppQueryService;

    private final MatchRepository matchRepository;
    private final MatchDetailRepository matchDetailRepository;
    private final MatchCommentaryRepository matchCommentaryRepository;
    private final FeaturedMatchRepository featuredMatchRepository;
    private final StadiumRepository stadiumRepository;

    /**
     * 앱 경기 상세 조회
     */
    public MatchAppDetailResponse getMatch(Long matchId) {

        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));

        MatchDetailDocument matchDetailDocument = matchDetailRepository.findById(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MATCH_DETAIL_NOT_FOUND));
        String currentCommentaryId = matchDetailDocument.getCurrentCommentaryId();
        String currentCommentaryImageUrl = null;
        if (matchDetailDocument.getCurrentCommentary() != null && currentCommentaryId != null) {
            currentCommentaryImageUrl = matchCommentaryRepository.findById(currentCommentaryId)
                    .filter(commentary -> matchId.equals(commentary.getMatchId()))
                    .map(MatchCommentaryDocument::getImageUrl)
                    .orElse(null);
        }

        Stadium stadium = match.getStadiumId() != null
                ? stadiumRepository.findById(match.getStadiumId()).orElse(null)
                : null;

        Long leagueId = match.getLeagueId();

        Map<Long, Set<Long>> teamIdsByLeagueId = new HashMap<>();
        teamIdsByLeagueId.put(leagueId, Set.of(match.getHomeId(), match.getAwayId()));

        Map<LeagueTeamKey, List<TeamStandingSummary>> teamStandings = teamStandingLookupService.getTeamStandings(teamIdsByLeagueId, match.getStartAt().toLocalDate());
        List<TeamStandingSummary> homeTeamStandings = teamStandings.getOrDefault(new LeagueTeamKey(leagueId, match.getHomeId()), List.of());
        List<TeamStandingSummary> awayTeamStandings = teamStandings.getOrDefault(new LeagueTeamKey(leagueId, match.getAwayId()), List.of());

        Map<Long, MatchOddsCategoryResponse> overseasOddsByMatchId =
                matchOddsAppQueryService.getOverseasWinDrawLossOddsByMatchIds(Set.of(matchId));

        return MatchAppDetailResponse.from(
                match,
                stadium,
                matchDetailDocument,
                currentCommentaryImageUrl,
                matchStatusDisplayResolver.resolve(match, matchDetailDocument),
                homeTeamStandings,
                awayTeamStandings,
                matchAppSportResponseMapperRegistry.mapDetail(match.getStatusCode(), matchDetailDocument),
                createOddsResponses(matchId, overseasOddsByMatchId)
        );
    }

    /**
     * 앱 경기 목록 조회 (상단고정/핫매치)
     */
    public MatchAppResponse getMatchesWithFeatured(LocalDate date, SportCode sportCode, Long leagueId) {

        LocalDate targetDate = resolveDate(date);
        List<Match> matches = findMatches(targetDate, sportCode, leagueId);
        Set<Long> matchIds = matches.stream().map(Match::getId).collect(Collectors.toSet());
        List<FeaturedMatch> featuredMatches = matchIds.isEmpty()
                ? List.of()
                : featuredMatchRepository.findAllByDisplayDateAndMatchIds(targetDate, matchIds).stream()
                        .filter(featured -> matchIds.contains(featured.getMatchId()))
                        .toList();
        Set<Long> featuredMatchIds = featuredMatches.stream()
                .map(FeaturedMatch::getMatchId)
                .collect(Collectors.toSet());
        List<Long> orderedRegularMatchIds = matches.stream()
                .filter(match -> !featuredMatchIds.contains(match.getId()))
                .sorted(REGULAR_MATCH_ORDER)
                .map(Match::getId)
                .toList();

        List<MatchAppLeagueGroupResponse> leagueGroupResponses = groupMatchesByLeague(matches);

        // Map<matchId, MatchAppLeagueGroupResponse> 생성 : matchId 로 해당 경기가 속한 리그 정보를 쉽게 찾기 위해
        Map<Long, MatchAppLeagueGroupResponse> leagueGroupByMatchId = new HashMap<>();
        for (MatchAppLeagueGroupResponse leagueGroupResponse : leagueGroupResponses) {
            leagueGroupResponse.getMatches().forEach(match -> {
                Long matchId = match.getId();
                leagueGroupByMatchId.put(matchId, leagueGroupResponse);
            });
        }

        // Map<matchId, MatchAppItemResponse> 생성 : matchId 로 기존 응답 DTO 를 쉽게 찾기 위해
        Map<Long, MatchAppItemResponse> matchItemByMatchId = leagueGroupResponses.stream()
                .flatMap(leagueGroup -> leagueGroup.getMatches().stream())
                .collect(Collectors.toUnmodifiableMap(
                        MatchAppItemResponse::getId,
                        Function.identity()
                ));

        List<MatchAppFeaturedItemResponse> pinnedMatches = new ArrayList<>();
        List<MatchAppFeaturedItemResponse> hotMatches = new ArrayList<>();

        for (FeaturedMatch featuredMatch : featuredMatches) {
            Long matchId = featuredMatch.getMatchId();

            MatchAppItemResponse matchItem = matchItemByMatchId.get(matchId);
            MatchAppLeagueGroupResponse leagueGroup = leagueGroupByMatchId.get(matchId);

            MatchAppFeaturedItemResponse featuredItem = withLeague(leagueGroup, matchItem);

            if (featuredMatch.getType() == FeaturedMatchType.PINNED) {
                pinnedMatches.add(featuredItem);
            } else if (featuredMatch.getType() == FeaturedMatchType.HOT_MATCH) {
                hotMatches.add(featuredItem);
            }
        }

        // 기존 경기 응답에서 상단고정,핫매치 경기 제외
        List<MatchAppLeagueGroupResponse> regularLeagueGroupResponses =
                excludeFeaturedMatches(leagueGroupResponses, featuredMatchIds);

        // 상단고정,핫매치 응답 조립
        MatchAppFeaturedSectionResponse featuredSectionResponse = MatchAppFeaturedSectionResponse.builder()
                .pinnedMatches(pinnedMatches)
                .hotMatches(hotMatches)
                .build();

        return MatchAppResponse.builder()
                .date(targetDate)
                .featuredMatches(featuredSectionResponse)
                .leagueMatches(regularLeagueGroupResponses)
                .orderedRegularMatchIds(orderedRegularMatchIds)
                .build();
    }

    private List<MatchAppLeagueGroupResponse> excludeFeaturedMatches(
            List<MatchAppLeagueGroupResponse> leagueGroupResponses,
            Set<Long> featuredMatchIds
    ) {
        if (featuredMatchIds.isEmpty()) {
            return leagueGroupResponses;
        }

        return leagueGroupResponses.stream()
                .map(leagueGroup -> {
                    List<MatchAppItemResponse> regularMatches = leagueGroup.getMatches().stream()
                            .filter(match -> !featuredMatchIds.contains(match.getId()))
                            .toList();

                    return MatchAppLeagueGroupResponse.builder()
                            .leagueId(leagueGroup.getLeagueId())
                            .leagueName(leagueGroup.getLeagueName())
                            .leagueImageUrl(leagueGroup.getLeagueImageUrl())
                            .sportCode(leagueGroup.getSportCode())
                            .matches(regularMatches)
                            .build();
                })
                .filter(leagueGroup -> !leagueGroup.getMatches().isEmpty())
                .toList();
    }

    /**
     * 앱 경기 목록 조회
     */
    private List<Match> findMatches(LocalDate date, SportCode sportCode, Long leagueId) {
        List<Match> matches = matchRepository.findAppMatches(
                date.atStartOfDay(),
                date.plusDays(1).atStartOfDay(),
                sportCode,
                leagueId,
                MatchAppStatusGroup.allStatuses(),
                MatchAppStatusGroup.IN_PLAY.getStatuses(),
                MatchAppStatusGroup.SCHEDULED.getStatuses(),
                MatchAppStatusGroup.ENDED.getStatuses()
        );
        if (matches.isEmpty()) {
            log.info("🟠해당 날짜 {} 에 대하여 조회되는 경기가 없습니다. sportCode={}, leagueId={}", date, sportCode, leagueId);
        }
        return matches;
    }

    /** 날짜가 다른 경기에도 앱 목록과 같은 정보를 제공하며 호출자가 정한 순서를 유지한다. */
    public List<MatchAppFeaturedItemResponse> getSelectedMatchItems(List<Match> matches) {
        Map<Long, MatchAppFeaturedItemResponse> items = new HashMap<>();
        for (var league : groupMatchesByLeague(matches)) {
            for (var item : league.getMatches()) {
                items.put(item.getId(), withLeague(league, item));
            }
        }
        return matches.stream().map(match -> items.get(match.getId())).toList();
    }

    private MatchAppFeaturedItemResponse withLeague(MatchAppLeagueGroupResponse league, MatchAppItemResponse item) {
        return MatchAppFeaturedItemResponse.builder()
                .leagueId(league.getLeagueId())
                .leagueName(league.getLeagueName())
                .leagueImageUrl(league.getLeagueImageUrl())
                .match(item)
                .build();
    }

    private List<MatchAppLeagueGroupResponse> groupMatchesByLeague(List<Match> matches) {
        if (matches.isEmpty()) {
            return List.of();
        }

        Map<Long, Stadium> stadiumById = loadStadiumsById(matches);

        // 경기 목록 조회 결과 기반으로 경기 상세 정보를 조회
        List<Long> matchIds = matches.stream()
                .map(Match::getId)
                .toList();

        // 경기 해외 배당률 조회
        Map<Long, MatchOddsCategoryResponse> overseasOddsByMatchId =
                matchOddsAppQueryService.getOverseasWinDrawLossOddsByMatchIds(Set.copyOf(matchIds));

        Map<Long, MatchDetailDocument> matchDetailById = matchDetailRepository.findAllById(matchIds).stream()
                .collect(toMap(
                        MatchDetailDocument::getId,
                        Function.identity(),
                        (first, second) -> first));
        Map<Long, String> commentaryImageUrlByMatchId = loadCurrentCommentaryImageUrls(matchDetailById);

        // 조회 정렬 순서를 유지하면서 리그별 경기 목록으로 그룹핑
        Map<Long, List<Match>> matchesByLeague = new LinkedHashMap<>();
        Map<LocalDate, Map<Long, Set<Long>>> teamsByDate = new LinkedHashMap<>();

        for (Match match : matches) {
            matchesByLeague.computeIfAbsent(match.getLeagueId(), newLeagueId -> new ArrayList<>())
                    .add(match);

            Set<Long> teamIds = teamsByDate.computeIfAbsent(match.getStartAt().toLocalDate(), date -> new LinkedHashMap<>())
                    .computeIfAbsent(match.getLeagueId(), leagueId -> new HashSet<>());
            teamIds.add(match.getHomeId());
            teamIds.add(match.getAwayId());
        }

        // 날짜에 따라 같은 리그의 시즌이 달라질 수 있다.
        Map<LocalDate, Map<LeagueTeamKey, List<TeamStandingSummary>>> standingsByDate = new HashMap<>();
        teamsByDate.forEach((date, teams) ->
                standingsByDate.put(date, teamStandingLookupService.getTeamStandings(teams, date)));

        // 리그 정보를 최상위로 두고, 각 리그 하위에 경기 목록을 반환
        return matchesByLeague.values().stream()
                .map(leagueMatches -> {
                    List<MatchAppItemResponse> appMatches = leagueMatches.stream()
                            .map(match -> {
                                MatchDetailDocument matchDetail = matchDetailById.get(match.getId());
                                var teamStandings = standingsByDate.get(match.getStartAt().toLocalDate());

                                return MatchAppItemResponse.from(
                                        match,
                                        match.getSport().getSportCode(),
                                        findStadium(stadiumById, match.getStadiumId()),
                                        matchDetail,
                                        commentaryImageUrlByMatchId.get(match.getId()),
                                        matchStatusDisplayResolver.resolve(match, matchDetail),
                                        teamStandings.getOrDefault(
                                                new LeagueTeamKey(match.getLeagueId(), match.getHomeId()),
                                                List.of()),
                                        teamStandings.getOrDefault(
                                                new LeagueTeamKey(match.getLeagueId(), match.getAwayId()),
                                                List.of()),
                                        matchAppSportResponseMapperRegistry.mapLiveSummary(match, matchDetail),
                                        createOddsResponses(match.getId(), overseasOddsByMatchId)
                                );
                            })
                            .toList();

                    Match firstMatch = leagueMatches.get(0);
                    return MatchAppLeagueGroupResponse.from(
                            firstMatch.getLeague(),
                            firstMatch.getSport().getSportCode(),
                            appMatches
                    );
                })
                .toList();
    }

    private Map<Long, String> loadCurrentCommentaryImageUrls(Map<Long, MatchDetailDocument> matchDetailById) {
        Set<String> commentaryIds = matchDetailById.values().stream()
                .filter(detail -> detail.getCurrentCommentary() != null)
                .map(MatchDetailDocument::getCurrentCommentaryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (commentaryIds.isEmpty()) {
            return Map.of();
        }

        return matchCommentaryRepository.findAllById(commentaryIds).stream()
                .filter(commentary -> commentary.getImageUrl() != null)
                .filter(commentary -> {
                    MatchDetailDocument detail = matchDetailById.get(commentary.getMatchId());
                    return detail != null && detail.getCurrentCommentary() != null
                            && commentary.getId().equals(detail.getCurrentCommentaryId());
                })
                .collect(toMap(MatchCommentaryDocument::getMatchId, MatchCommentaryDocument::getImageUrl));
    }

    /**
     * 현재 지원 중인 해외 배당률이 있으면 카테고리 목록으로 반환한다.
     */
    private List<MatchOddsCategoryResponse> createOddsResponses(
            Long matchId,
            Map<Long, MatchOddsCategoryResponse> overseasOddsByMatchId
    ) {
        MatchOddsCategoryResponse overseasOdds = overseasOddsByMatchId.get(matchId);
        return overseasOdds == null ? List.of() : List.of(overseasOdds);
    }

    private LocalDate resolveDate(LocalDate date) {
        return date != null ? date : LocalDate.now(ZoneId.of(SEOUL_TIME_ZONE));
    }

    private Stadium findStadium(Map<Long, Stadium> stadiumById, Long stadiumId) {
        return stadiumId == null ? null : stadiumById.get(stadiumId);
    }

    private Map<Long, Stadium> loadStadiumsById(List<Match> matches) {
        Set<Long> stadiumIds = matches.stream()
                .filter(match -> match.getTemporaryStadium() == null)
                .map(Match::getStadiumId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (stadiumIds.isEmpty()) {
            return Map.of();
        }

        return stadiumRepository.findAllByIds(stadiumIds).stream()
                .collect(toMap(
                        Stadium::getId,
                        Function.identity(),
                        (first, second) -> first));
    }

}
