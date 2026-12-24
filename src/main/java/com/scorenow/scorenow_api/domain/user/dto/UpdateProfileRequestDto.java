package com.scorenow.scorenow_api.domain.user.dto;

import com.fasterxml.jackson.annotation.JsonSetter;

import io.swagger.v3.oas.annotations.media.Schema;

public class UpdateProfileRequestDto {

    private boolean profileProvided;
    private boolean bannerProvided;

    @Schema(nullable = true, maxLength = 2048, description = "프로필 이미지 URL. null이면 삭제, 생략하면 유지")
    private String profileImageUrl;
    @Schema(nullable = true, maxLength = 2048, description = "배너 이미지 URL. null이면 삭제, 생략하면 유지")
    private String bannerImageUrl;

    @JsonSetter
    public void setProfileImageUrl(String url) {
        profileProvided = true;
        profileImageUrl = url;
    }

    @JsonSetter
    public void setBannerImageUrl(String url) {
        bannerProvided = true;
        bannerImageUrl = url;
    }

    public boolean hasProfileImageUrl() {
        return profileProvided;
    }

    public boolean hasBannerImageUrl() {
        return bannerProvided;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public String getBannerImageUrl() {
        return bannerImageUrl;
    }
}
