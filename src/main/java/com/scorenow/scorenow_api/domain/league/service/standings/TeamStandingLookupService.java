package com.scorenow.scorenow_api.domain.league.service.standings;

import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.document.LeagueSeasonStandingsDataDocument;
import com.scorenow.scorenow_api.domain.league.document.LeagueSeasonStandingsDataDocument.GroupMapping;
import com.scorenow.scorenow_api.domain.league.entity.LeagueSeason;
import com.scorenow.scorenow_api.domain.league.entity.LeagueSeasonStandings;
import com.scorenow.scorenow_api.domain.league.entity.LeagueSeasonStandingsType;
import com.scorenow.scorenow_api.domain.league.repository.LeagueSeasonRepository;
import com.scorenow.scorenow_api.domain.league.repository.LeagueSeasonStandingsMongoRepository;
import com.scorenow.scorenow_api.domain.league.repository.LeagueSeasonStandingsRepository;
import com.scorenow.scorenow_api.domain.league.service.standings.extractor.TeamStandingExtractorRegistry;
import com.scorenow.scorenow_api.domain.league.service.standings.model.ExternalTeamStandingKey;
import com.scorenow.scorenow_api.domain.league.service.standings.model.LeagueTeamKey;
import com.scorenow.scorenow_api.domain.league.service.standings.model.TeamStandingSummary;
import com.scorenow.scorenow_api.domain.team.entity.TeamExternalMapping;
import com.scorenow.scorenow_api.domain.team.repository.TeamExternalMappingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static java.util.Comparator.comparing;

@Service
@RequiredArgsConstructor
public class TeamStandingLookupService {

    private final TeamExternalMappingRepository teamExternalMappingRepository;

    private final LeagueSeasonRepository leagueSeasonRepository;
    private final LeagueSeasonStandingsRepository leagueSeasonStandingsRepository;
    private final LeagueSeasonStandingsMongoRepository leagueSeasonStandingsMongoRepository;

    private final TeamStandingExtractorRegistry teamStandingExtractorRegistry;

    public Map<LeagueTeamKey, List<TeamStandingSummary>> getTeamStandings(Map<Long, Set<Long>> teamIdsByLeague, LocalDate date) {

        return getTeamStandingsByDate(Map.of(date, teamIdsByLeague)).getOrDefault(date, Map.of());
    }

    public Map<LocalDate, Map<LeagueTeamKey, List<TeamStandingSummary>>> getTeamStandingsByDate(
            Map<LocalDate, Map<Long, Set<Long>>> teamsByDate) {
        var datesBySeason = findDatesBySeason(teamsByDate);
        if (datesBySeason.isEmpty()) return Map.of();

        var standings = leagueSeasonStandingsRepository.findAllByLeagueSeasonIds(List.copyOf(datesBySeason.keySet()))
                .stream().filter(row -> row.getStandingsType() == LeagueSeasonStandingsType.EXTERNAL_DATA).toList();
        var datesByStanding = standings.stream().collect(Collectors.toMap(
                LeagueSeasonStandings::getId, row -> datesBySeason.get(row.getLeagueSeasonId())));

        // 같은 팀의 순위도 시즌마다 다르므로 순위표별로 보존하고, 팀 ID만 일괄 변환한다.
        Map<Long, Map<ExternalTeamStandingKey, List<TeamStandingSummary>>> extracted = new HashMap<>();
        for (var document : findStandingsDocuments(standings)) {
            extracted.put(document.getLeagueSeasonStandingsId(),
                    teamStandingExtractorRegistry.extract(document, getVisibleGroupMappings(document)));
        }
        var externalKeys = extracted.values().stream().flatMap(table -> table.keySet().stream()).collect(Collectors.toSet());
        var internalIds = findInternalTeamIdsByExternalKey(externalKeys);

        Map<LocalDate, Map<LeagueTeamKey, List<TeamStandingSummary>>> result = new HashMap<>();
        extracted.forEach((standingId, table) -> table.forEach((key, summaries) -> {
            Long teamId = internalIds.get(key);
            if (teamId == null) return;
            for (LocalDate date : datesByStanding.get(standingId)) {
                if (teamsByDate.get(date).getOrDefault(key.getLeagueId(), Set.of()).contains(teamId)) {
                    result.computeIfAbsent(date, ignored -> new HashMap<>())
                            .put(new LeagueTeamKey(key.getLeagueId(), teamId), sortByGroupOrder(summaries));
                }
            }
        }));
        return result;
    }

    private Map<Long, List<LocalDate>> findDatesBySeason(Map<LocalDate, Map<Long, Set<Long>>> teamsByDate) {
        Map<Long, List<LocalDate>> datesByLeague = new HashMap<>();
        teamsByDate.forEach((date, teams) -> teams.keySet().forEach(leagueId ->
                datesByLeague.computeIfAbsent(leagueId, ignored -> new ArrayList<>()).add(date)));
        if (datesByLeague.isEmpty()) return Map.of();

        var seasons = leagueSeasonRepository.findOverlappingSeasons(datesByLeague.keySet(),
                Collections.min(teamsByDate.keySet()), Collections.max(teamsByDate.keySet()));
        Map<Long, List<LocalDate>> datesBySeason = new LinkedHashMap<>();
        for (LeagueSeason season : seasons) {
            var dates = datesByLeague.get(season.getLeagueId()).stream()
                    .filter(date -> !date.isBefore(season.getSeasonStartAt()) && !date.isAfter(season.getSeasonEndAt()))
                    .toList();
            if (!dates.isEmpty()) datesBySeason.put(season.getId(), dates);
        }
        return datesBySeason;
    }

    private List<LeagueSeasonStandingsDataDocument> findStandingsDocuments(List<LeagueSeasonStandings> leagueSeasonStandings) {
        List<Long> leagueSeasonStandingsIds = leagueSeasonStandings.stream()
                .map(LeagueSeasonStandings::getId)
                .toList();

        if (leagueSeasonStandingsIds.isEmpty()) {
            return List.of();
        }

        return leagueSeasonStandingsMongoRepository.findAllByLeagueSeasonStandingsIdIn(leagueSeasonStandingsIds);
    }

    private Map<String, GroupMapping> getVisibleGroupMappings(LeagueSeasonStandingsDataDocument document) {
        if (document.getGroupMappings() == null) {
            return Map.of();
        }

        return document.getGroupMappings().stream()
                .filter(GroupMapping::isVisibleInMatchList)
                .collect(Collectors.toUnmodifiableMap(GroupMapping::getGroupKey, Function.identity()));
    }

    private Map<ExternalTeamStandingKey, Long> findInternalTeamIdsByExternalKey(
            Collection<ExternalTeamStandingKey> externalKeys) {

        Map<DataOrigin, Set<String>> externalTeamIdsByProvider = groupExternalTeamIdsByProvider(externalKeys);
        Map<ExternalTeamStandingKey, Long> internalTeamIdsByExternalKey = new HashMap<>();

        // Repository 메서드는 provider 하나와 여러 externalTeamId를 받으므로
        // provider 수만큼만 일괄 조회한다. 팀 수만큼 조회하지 않는다.
        for (Map.Entry<DataOrigin, Set<String>> entry : externalTeamIdsByProvider.entrySet()) {
            DataOrigin provider = entry.getKey();
            Set<String> externalTeamIds = entry.getValue();

            List<TeamExternalMapping> mappings = teamExternalMappingRepository
                    .findAllByProviderAndApiTeamIdIn(provider, externalTeamIds);
            Map<String, Long> internalTeamIdsByExternalTeamId = toInternalTeamIdsByExternalTeamId(mappings);

            for (ExternalTeamStandingKey externalKey : externalKeys) {
                if (externalKey.getDataOrigin() != provider) {
                    continue;
                }

                Long internalTeamId = internalTeamIdsByExternalTeamId.get(externalKey.getExternalTeamId());
                if (internalTeamId != null) {
                    internalTeamIdsByExternalKey.put(externalKey, internalTeamId);
                }
            }
        }

        return internalTeamIdsByExternalKey;
    }

    private Map<DataOrigin, Set<String>> groupExternalTeamIdsByProvider(
            Collection<ExternalTeamStandingKey> externalKeys) {

        Map<DataOrigin, Set<String>> externalTeamIdsByProvider = new EnumMap<>(DataOrigin.class);

        for (ExternalTeamStandingKey externalKey : externalKeys) {
            externalTeamIdsByProvider
                    .computeIfAbsent(externalKey.getDataOrigin(), provider -> new HashSet<>())
                    .add(externalKey.getExternalTeamId());
        }

        return externalTeamIdsByProvider;
    }

    private Map<String, Long> toInternalTeamIdsByExternalTeamId(List<TeamExternalMapping> mappings) {
        Map<String, Long> internalTeamIdsByExternalTeamId = new HashMap<>();

        for (TeamExternalMapping mapping : mappings) {
            internalTeamIdsByExternalTeamId.put(mapping.getApiTeamId(), mapping.getInternalTeamId());
        }

        return internalTeamIdsByExternalTeamId;
    }

    private List<TeamStandingSummary> sortByGroupOrder(List<TeamStandingSummary> standings) {
        return standings.stream()
                .sorted(comparing(
                        TeamStandingSummary::getGroupOrder,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(
                                TeamStandingSummary::getGroupName,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

}
