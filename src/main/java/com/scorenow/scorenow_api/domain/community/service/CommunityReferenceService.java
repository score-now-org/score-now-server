package com.scorenow.scorenow_api.domain.community.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.scorenow.scorenow_api.domain.community.entity.CommunityComment;
import com.scorenow.scorenow_api.domain.community.entity.CommunityCommentStatus;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPost;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPostStatus;
import com.scorenow.scorenow_api.domain.community.repository.CommunityCommentRepository;
import com.scorenow.scorenow_api.domain.community.repository.CommunityPostRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserBlockRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CommunityReferenceService {

	private final CommunityPostRepository postRepository;
	private final CommunityCommentRepository commentRepository;
	private final UserBlockRepository blocks;

	public CommunityPost requireVisiblePost(Long postId, Long viewerId) {
		CommunityPost post = requireActivePost(postId);
		if (viewerId != null && blocks.existsByBlocker_IdAndBlocked_Id(viewerId, post.getAuthor().getId())) {
			throw new BusinessException(ErrorCode.COMMUNITY_POST_NOT_FOUND);
		}
		return post;
	}

	public CommunityPost requireActivePost(Long postId) {
		return postRepository.findByIdAndStatus(postId, CommunityPostStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(ErrorCode.COMMUNITY_POST_NOT_FOUND));
	}

	@Transactional
	public CommunityPost requireActivePostForUpdate(Long postId) {
		return postRepository.findByIdAndStatusForUpdate(postId, CommunityPostStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(ErrorCode.COMMUNITY_POST_NOT_FOUND));
	}

	public CommunityComment requireActiveComment(Long commentId) {
		return commentRepository.findByIdAndStatus(commentId, CommunityCommentStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(ErrorCode.COMMUNITY_COMMENT_NOT_FOUND));
	}

	public CommunityComment requireVisibleComment(Long commentId, Long viewerId) {
		CommunityComment comment = requireActiveComment(commentId);
		if (blocks.existsByBlocker_IdAndBlocked_Id(viewerId, comment.getAuthorId())) {
			throw new BusinessException(ErrorCode.COMMUNITY_COMMENT_NOT_FOUND);
		}
		return comment;
	}

	public CommunityComment requireActiveParentComment(Long postId, Long parentCommentId, Long viewerId) {
		if (parentCommentId == null) {
			return null;
		}

		CommunityComment parentComment = requireVisibleComment(parentCommentId, viewerId);
		if (!parentComment.getPostId().equals(postId)) {
			throw new BusinessException(ErrorCode.COMMUNITY_COMMENT_NOT_FOUND);
		}

		return parentComment;
	}
}
