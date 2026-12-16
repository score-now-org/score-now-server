package com.scorenow.scorenow_api.domain.user.dto;

import java.util.List;

import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppFeaturedItemResponse;

public record FavoriteMatchSliceResponse(List<MatchAppFeaturedItemResponse> matches, Long nextCursor, boolean hasNext) {}
