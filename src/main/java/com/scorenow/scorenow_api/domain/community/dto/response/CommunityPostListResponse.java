package com.scorenow.scorenow_api.domain.community.dto.response;

import java.time.LocalDateTime;

import com.scorenow.scorenow_api.domain.community.entity.CommunityCategory;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPost;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class CommunityPostListResponse {

	private Long id;
	private CommunityCategory category;
	private String categoryName;
	private String title;
	private Long authorId;
	private String authorNickname;
	private boolean hasImages;
	private long viewCount;
	private long likeCount;
	private long commentCount;
	private LocalDateTime createdAt;

	public static CommunityPostListResponse of(CommunityPost post, boolean hasImages) {
		return CommunityPostListResponse.builder()
			.id(post.getId())
			.category(post.getCategory())
			.categoryName(post.getCategory().getDisplayName())
			.title(post.getTitle())
			.authorId(post.getAuthor().getId())
			.authorNickname(post.getCurrentAuthorNickname())
			.hasImages(hasImages)
			.viewCount(post.getViewCount())
			.likeCount(post.getLikeCount())
			.commentCount(post.getCommentCount())
			.createdAt(post.getCreatedAt())
			.build();
	}
}
