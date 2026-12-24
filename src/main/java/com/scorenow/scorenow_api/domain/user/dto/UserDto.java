package com.scorenow.scorenow_api.domain.user.dto;

import com.scorenow.scorenow_api.domain.user.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class UserDto {
    private Long id;
    private String socialId;
    private String nickname;
    private String profileImageUrl;
    private String bannerImageUrl;

    public static UserDto from(User user) {
        return UserDto.builder()
                .id(user.getId())
                .socialId(user.getSocialId())
                .nickname(user.getNickname())
                .profileImageUrl(user.getProfileImageUrl())
                .bannerImageUrl(user.getBannerImageUrl())
                .build();
    }
}
