package com.scorenow.scorenow_api.domain.match.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.match.controller.AdminMatchCommentaryController;
import com.scorenow.scorenow_api.domain.match.document.MatchCommentaryDocument;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.dto.response.AdminMatchCommentaryResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppItemResponse;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.FakeFileStorage;
import com.scorenow.scorenow_api.domain.match.repository.FakeMatchCommentaryRepository;
import com.scorenow.scorenow_api.domain.match.repository.FakeMatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import com.scorenow.scorenow_api.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatRuntimeException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class MatchCommentaryServiceTest {
    private MatchCommentaryService matchCommentaryService;
    private FakeMatchCommentaryRepository matchCommentaryRepository;
    private FakeMatchDetailRepository matchDetailRepository;
    private FakeFileStorage fileStorage;

    @Mock
    private MatchRepository matchRepository;

    @Mock
    private MatchRealtimeEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        matchCommentaryRepository = new FakeMatchCommentaryRepository();
        matchDetailRepository = new FakeMatchDetailRepository();
        fileStorage = new FakeFileStorage();
        matchCommentaryService = new MatchCommentaryService(matchCommentaryRepository, matchDetailRepository, matchRepository, fileStorage, eventPublisher);
    }

    @Test
    void 중계_정보에는_가장_최신의_중계_멘트만_조회된다() {
        MatchDetailDocument matchDetailDocument = createMatchDetailDocument();
        Long matchId = matchDetailDocument.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);

        matchCommentaryService.saveCommentary(matchId, "손흥민 오늘 최고네요.", true, true, null);
        matchCommentaryService.saveCommentary(matchId, "이니에스타 오늘 좋네요.", true, false, null);

        assertThat(matchDetailDocument.getCurrentCommentary()).isEqualTo("이니에스타 오늘 좋네요.");
    }

    @Test
    void 중계_멘트_저장_ON_상태에서만_등록된_중계_멘트만_조회된다() {
        MatchDetailDocument matchDetailDocument = createMatchDetailDocument();
        Long matchId = matchDetailDocument.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);

        // 중계 멘트 저장 ON (3건)
        boolean recordEnabled = true;
        matchCommentaryService.saveCommentary(matchId, "메시 오늘 좋네요.", true, recordEnabled, null);
        matchCommentaryService.saveCommentary(matchId, "호날두 오늘 별로네요.", false, recordEnabled, null);
        matchCommentaryService.saveCommentary(matchId, "손흥민 오늘 최고네요.", false, recordEnabled, null);

        // 중계 멘트 저장 OFF (2건)
        recordEnabled = false;
        matchCommentaryService.saveCommentary(matchId, "모드리치 오늘 좋네요.", false, recordEnabled, null);
        matchCommentaryService.saveCommentary(matchId, "이니에스타 오늘 좋네요.", false, recordEnabled, null);

        List<AdminMatchCommentaryResponse> commentaries = matchCommentaryService.getCommentariesByMatchId(matchId);

        assertThat(commentaries.size()).isEqualTo(3);
        assertThat(commentaries)
                .extracting(AdminMatchCommentaryResponse::getContent, AdminMatchCommentaryResponse::isHighlighted)
                .containsExactlyInAnyOrder(
                        tuple("메시 오늘 좋네요.", true),
                        tuple("호날두 오늘 별로네요.", false),
                        tuple("손흥민 오늘 최고네요.", false)
                );
    }

    @Test
    void 존재하지_않는_경기에_중계멘트_저장시_예외가_발생한다() {
        Long invalidMatchId = 999L;
        given(matchRepository.existsById(invalidMatchId)).willReturn(false);

        assertThatRuntimeException()
                .isThrownBy(() -> matchCommentaryService.saveCommentary(invalidMatchId, "메시 오늘 좋네요.", false, true, null));
    }

    @Test
    void 중계_멘트를_저장하는데_MatchDetailDocument가_없으면_예외가_발생한다() {
        Long matchId = 10L;
        given(matchRepository.existsById(matchId)).willReturn(true);

        assertThatThrownBy(() -> matchCommentaryService.saveCommentary(matchId, "중계 멘트 입니다.", false, true, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage(ErrorCode.MATCH_DETAIL_NOT_FOUND.getMessage());
    }

    @Test
    void 중계글_모음은_본문과_저장한_이미지_URL을_함께_반환한다() throws Exception {
        MatchDetailDocument detail = createMatchDetailDocument();
        Long matchId = detail.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);
        var image = new MockMultipartFile("image", "play.png", "image/png", new byte[]{1});
        matchCommentaryService.saveCommentary(matchId, "이미지 첨부", false, true, image);
        String imageCommentaryId = detail.getCurrentCommentaryId();
        String imageUrl = matchCommentaryRepository.findById(imageCommentaryId).orElseThrow().getImageUrl();
        assertThat(imageUrl).isNotBlank();
        matchCommentaryService.saveCommentary(matchId, "텍스트만 등록", false, true, null);
        matchCommentaryService.saveCommentary(matchId, "기록 저장 OFF", false, false, image);

        var mvc = MockMvcBuilders.standaloneSetup(new AdminMatchCommentaryController(matchCommentaryService)).build();
        var json = mvc.perform(get("/api/v1/admin/matches/{matchId}/commentaries", matchId)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        var mapper = new ObjectMapper();
        var commentaries = mapper.readTree(json).get("data");

        assertThat(commentaries).extracting(item -> item.path("content").asText(), item -> item.get("imageUrl"))
                .containsExactlyInAnyOrder(
                        tuple("이미지 첨부", mapper.getNodeFactory().textNode(imageUrl)),
                        tuple("텍스트만 등록", mapper.getNodeFactory().nullNode()));
    }

    @Test
    void 같은_내용의_중계글을_고유_ID로_구분하고_이전_글만_삭제한다() throws Exception {
        MatchDetailDocument detail = createMatchDetailDocument();
        Long matchId = detail.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);
        matchCommentaryService.saveCommentary(matchId, "홈팀 공격", true, true, null);
        String olderId = detail.getCurrentCommentaryId();
        matchCommentaryService.saveCommentary(matchId, "홈팀 공격", true, true, null);
        String currentId = detail.getCurrentCommentaryId();
        clearInvocations(eventPublisher);

        var mvc = MockMvcBuilders.standaloneSetup(new AdminMatchCommentaryController(matchCommentaryService)).build();
        var json = mvc.perform(get("/api/v1/admin/matches/{matchId}/commentaries", matchId)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        var commentaries = new ObjectMapper().readTree(json).get("data");
        assertThat(commentaries).extracting(item -> item.get("commentaryId").asText())
                .containsExactlyInAnyOrder(olderId, currentId)
                .doesNotHaveDuplicates();

        mvc.perform(delete("/api/v1/admin/matches/{matchId}/commentaries/{commentaryId}", matchId, olderId)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertThat(matchCommentaryRepository.findById(olderId)).isEmpty();
        assertThat(matchCommentaryService.getCommentariesByMatchId(matchId))
                .extracting(AdminMatchCommentaryResponse::getCommentaryId).containsExactly(currentId);
        assertThat(detail.getCurrentCommentaryId()).isEqualTo(currentId);
        assertThat(detail.getCurrentCommentary()).isEqualTo("홈팀 공격");
        assertThat(detail.isCurrentCommentaryHighlighted()).isTrue();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 다른_경기와_미표시_및_미존재_중계글의_삭제는_404를_반환한다() throws Exception {
        Long matchId = 10L;
        var hidden = matchCommentaryRepository.save(MatchCommentaryDocument.builder()
                .matchId(matchId).visible(false).build());
        var otherMatch = matchCommentaryRepository.save(MatchCommentaryDocument.builder()
                .matchId(20L).build());
        var mvc = MockMvcBuilders.standaloneSetup(new AdminMatchCommentaryController(matchCommentaryService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        for (String commentaryId : List.of(hidden.getId(), otherMatch.getId(), "missing-id")) {
            mvc.perform(delete("/api/v1/admin/matches/{matchId}/commentaries/{commentaryId}", matchId, commentaryId)
                            .accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value(ErrorCode.MATCH_COMMENTARY_NOT_FOUND.getCode()));
        }

        assertThat(matchCommentaryRepository.findById(hidden.getId())).contains(hidden);
        assertThat(matchCommentaryRepository.findById(otherMatch.getId())).contains(otherMatch);
        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = SportCode.class, names = {"FOOTBALL", "BASEBALL"})
    void 현재_중계글_삭제는_문서를_제거하고_앱_목록과_상세의_표시를_비운다(SportCode sportCode) {
        MatchDetailDocument storedDetail = matchDetailRepository.save(MatchDetailDocument.builder().type(sportCode).build());
        Long matchId = storedDetail.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);
        matchCommentaryService.saveCommentary(matchId, "이전 중계 멘트", true, true, null);
        matchCommentaryService.saveCommentary(matchId, "현재 중계 멘트", true, true, null);
        String currentId = storedDetail.getCurrentCommentaryId();
        verify(eventPublisher).publishCommentaryChanged(matchId, currentId, "현재 중계 멘트", true, null);
        verify(eventPublisher, org.mockito.Mockito.times(2)).publishMatchChanged(
                org.mockito.ArgumentMatchers.eq(matchId), org.mockito.ArgumentMatchers.eq(sportCode),
                org.mockito.ArgumentMatchers.argThat(map -> map.get("commentary") != null));
        clearInvocations(eventPublisher);

        matchCommentaryService.deleteCommentary(matchId, currentId);

        assertThat(matchCommentaryRepository.findById(currentId)).isEmpty();
        assertThat(matchCommentaryService.getCommentariesByMatchId(matchId))
                .extracting(AdminMatchCommentaryResponse::getContent).containsExactly("이전 중계 멘트");
        MatchDetailDocument detail = matchDetailRepository.findById(matchId).orElseThrow();
        assertThat(detail.getCurrentCommentaryId()).isNull();
        assertThat(detail.isCurrentCommentaryHighlighted()).isFalse();
        Match match = Match.builder()
                .id(matchId)
                .homeTeam(Team.builder().kName("홈팀").build())
                .awayTeam(Team.builder().kName("원정팀").build())
                .startAt(LocalDateTime.of(2026, 12, 2, 19, 0))
                .statusCode(MatchStatus.IN_PLAY)
                .build();
        var itemResponse = MatchAppItemResponse.from(match, SportCode.FOOTBALL, null, detail,
                null, null, List.of(), List.of(), null, List.of());
        var detailResponse = MatchAppDetailResponse.from(match, null, detail,
                null, null, List.of(), List.of(), null, List.of());
        assertThat(itemResponse.getCurrentCommentary()).isNull();
        assertThat(itemResponse.getIsCurrentCommentaryHighlighted()).isNull();
        assertThat(detailResponse.currentCommentary()).isNull();
        assertThat(detailResponse.isCurrentCommentaryHighlighted()).isNull();
        verify(eventPublisher).publishMatchChanged(matchId, sportCode,
                java.util.Collections.singletonMap("commentary", null));
        verifyNoMoreInteractions(eventPublisher);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 현재_멘트_삭제가_중간에_실패하면_같은_요청으로_재시도한다(boolean failClearing) {
        var detail = createMatchDetailDocument();
        Long matchId = detail.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);
        matchCommentaryService.saveCommentary(matchId, "현재 멘트", true, true, null);
        String commentaryId = detail.getCurrentCommentaryId();
        clearInvocations(eventPublisher);

        var detailStore = spy(matchDetailRepository);
        var commentaryStore = spy(matchCommentaryRepository);
        if (failClearing) {
            doThrow(new IllegalStateException("detail write failed")).doCallRealMethod()
                    .when(detailStore).clearCurrentCommentaryIfMatches(matchId, commentaryId);
        } else {
            doThrow(new IllegalStateException("commentary delete failed")).doCallRealMethod()
                    .when(commentaryStore).deleteVisibleCommentary(matchId, commentaryId);
        }
        var service = new MatchCommentaryService(
                commentaryStore, detailStore, matchRepository, fileStorage, eventPublisher);

        assertThatThrownBy(() -> service.deleteCommentary(matchId, commentaryId))
                .isInstanceOf(IllegalStateException.class);
        assertThat(service.getCommentariesByMatchId(matchId))
                .extracting(AdminMatchCommentaryResponse::getCommentaryId).containsExactly(commentaryId);
        if (failClearing) {
            assertThat(detail.getCurrentCommentary()).isEqualTo("현재 멘트");
            verifyNoInteractions(eventPublisher);
        } else {
            assertThat(detail.getCurrentCommentary()).isNull();
            verify(eventPublisher).publishMatchChanged(matchId, SportCode.FOOTBALL,
                    java.util.Collections.singletonMap("commentary", null));
        }

        service.deleteCommentary(matchId, commentaryId);

        assertThat(detail.getCurrentCommentary()).isNull();
        assertThat(service.getCommentariesByMatchId(matchId)).isEmpty();
        verify(eventPublisher).publishMatchChanged(matchId, SportCode.FOOTBALL,
                java.util.Collections.singletonMap("commentary", null));
        verifyNoMoreInteractions(eventPublisher);
    }

    @Test
    void 삭제_중_등록된_새_현재_멘트를_유지한다() {
        var detail = createMatchDetailDocument();
        Long matchId = detail.getId();
        given(matchRepository.existsById(matchId)).willReturn(true);
        matchCommentaryService.saveCommentary(matchId, "이전 멘트", false, true, null);
        String oldId = detail.getCurrentCommentaryId();
        var detailStore = spy(matchDetailRepository);
        doAnswer(invocation -> {
            matchCommentaryService.saveCommentary(matchId, "새 멘트", true, true, null);
            clearInvocations(eventPublisher);
            return invocation.callRealMethod();
        }).when(detailStore).clearCurrentCommentaryIfMatches(matchId, oldId);
        var service = new MatchCommentaryService(
                matchCommentaryRepository, detailStore, matchRepository, fileStorage, eventPublisher);

        service.deleteCommentary(matchId, oldId);

        assertThat(detail.getCurrentCommentary()).isEqualTo("새 멘트");
        assertThat(detail.isCurrentCommentaryHighlighted()).isTrue();
        assertThat(service.getCommentariesByMatchId(matchId))
                .extracting(AdminMatchCommentaryResponse::getContent).containsExactly("새 멘트");
        verifyNoInteractions(eventPublisher);
    }

    private MatchDetailDocument createMatchDetailDocument() {
        return matchDetailRepository.save(MatchDetailDocument.builder().type(SportCode.FOOTBALL).build());
    }

}
