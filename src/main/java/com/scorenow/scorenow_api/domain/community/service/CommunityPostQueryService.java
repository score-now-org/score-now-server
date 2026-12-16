package com.scorenow.scorenow_api.domain.community.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.scorenow.scorenow_api.domain.community.dto.response.CommunityPostDetailResponse;
import com.scorenow.scorenow_api.domain.community.dto.response.CommunityPostImageResponse;
import com.scorenow.scorenow_api.domain.community.dto.response.CommunityPostListResponse;
import com.scorenow.scorenow_api.domain.community.dto.response.CommunityPostSliceResponse;
import com.scorenow.scorenow_api.domain.community.entity.CommunityBoardType;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPost;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPostReaction;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPostSort;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPostStatus;
import com.scorenow.scorenow_api.domain.community.entity.CommunityReactionType;
import com.scorenow.scorenow_api.domain.community.repository.CommunityPostImageRepository;
import com.scorenow.scorenow_api.domain.community.repository.CommunityPostReactionRepository;
import com.scorenow.scorenow_api.domain.community.repository.CommunityPostRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CommunityPostQueryService {

	private static final int DEFAULT_SIZE = 20;
	private static final int MAX_SIZE = 100;
	private static final int POPULAR_TOP_MAX_SIZE = 3;
	private static final int POPULAR_ROLLING_MAX_SIZE = 5;
	private static final int POPULAR_CANDIDATE_LIMIT = 500;

	private final CommunityPostRepository postRepository;
	private final CommunityPostReactionRepository reactionRepository;
	private final CommunityPostImageRepository imageRepository;
	private final CommunityImageService imageService;
	private final CommunityAuthService authService;

	@Transactional(readOnly = true)
	public CommunityPostSliceResponse getPosts(Long viewerId, CommunityBoardType boardType, CommunityPostSort sort, Long cursor,
		Long cursorLikeCount, int size) {
		int normalizedSize = normalizeSize(size);
		CommunityBoardType normalizedBoardType = boardType == null ? CommunityBoardType.ALL : boardType;
		CommunityPostSort normalizedSort = sort == null ? CommunityPostSort.LATEST : sort;
		if (cursorLikeCount != null && (normalizedSort != CommunityPostSort.RECOMMENDED
			|| cursor == null || cursor <= 0 || cursorLikeCount < 0)) {
			throw new BusinessException(ErrorCode.INVALID_PARAMETER);
		}

		if (normalizedBoardType.isPopular()) {
			return createSlice(getPopularPosts(viewerId, normalizedSort, cursor, cursorLikeCount, normalizedSize + 1),
				normalizedSize, normalizedSort);
		}

		List<CommunityPost> posts = postRepository.searchActivePosts(viewerId, normalizedBoardType, normalizedSort, cursor,
			cursorLikeCount, normalizedSize + 1);
		return createSlice(posts, normalizedSize, normalizedSort);
	}

	@Transactional(readOnly = true)
	public CommunityPostSliceResponse getMyPosts(Long userId, Long cursor, int size) {
		Long loginUserId = authService.requireLogin(userId);
		int normalizedSize = normalizeSize(size);

		List<CommunityPost> posts = postRepository.searchMyPosts(loginUserId, cursor, normalizedSize + 1);
		return createSlice(posts, normalizedSize, CommunityPostSort.LATEST);
	}

	@Transactional(readOnly = true)
	public List<CommunityPostListResponse> getPopularRollingPosts(Long viewerId, Integer size) {
		int normalizedSize = normalizePopularSize(size, POPULAR_ROLLING_MAX_SIZE);
		return toListResponses(getPopularPosts(viewerId, CommunityPostSort.LATEST, null, null, normalizedSize));
	}

	@Transactional(readOnly = true)
	public List<CommunityPostListResponse> getPopularTopPosts(Long viewerId, Integer size) {
		int normalizedSize = normalizePopularSize(size, POPULAR_TOP_MAX_SIZE);
		return toListResponses(getPopularPosts(viewerId, CommunityPostSort.LATEST, null, null, normalizedSize));
	}

	@Transactional
	public CommunityPostDetailResponse getPostDetail(Long postId, Long userId) {
		int updatedRows = postRepository.increaseViewCount(postId, CommunityPostStatus.ACTIVE, userId);
		if (updatedRows == 0) {
			throw new BusinessException(ErrorCode.COMMUNITY_POST_NOT_FOUND);
		}

		CommunityPost post = postRepository.findByIdAndStatus(postId, CommunityPostStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(ErrorCode.COMMUNITY_POST_NOT_FOUND));

		List<CommunityPostImageResponse> images = imageService.toResponses(
			imageRepository.findByPost_IdOrderBySortOrderAsc(postId)
		);

		CommunityReactionType currentReaction = userId == null ? null
			: reactionRepository.findByPost_IdAndUser_Id(postId, userId)
				.map(CommunityPostReaction::getType)
				.orElse(null);

		return CommunityPostDetailResponse.of(post, images, currentReaction);
	}

	private CommunityPostSliceResponse createSlice(List<CommunityPost> posts, int size, CommunityPostSort sort) {
		boolean hasNext = posts.size() > size;
		List<CommunityPost> slicedPosts = hasNext ? posts.subList(0, size) : posts;
		Long nextCursor = slicedPosts.isEmpty() ? null : slicedPosts.get(slicedPosts.size() - 1).getId();
		Long nextCursorLikeCount = sort != CommunityPostSort.RECOMMENDED || slicedPosts.isEmpty()
			? null : slicedPosts.get(slicedPosts.size() - 1).getLikeCount();

		return CommunityPostSliceResponse.of(toListResponses(slicedPosts), nextCursor, nextCursorLikeCount, hasNext);
	}

	private List<CommunityPostListResponse> toListResponses(List<CommunityPost> posts) {
		Set<Long> postIdsWithImages = getPostIdsWithImages(posts);

		return posts.stream()
			.map(post -> CommunityPostListResponse.of(post, postIdsWithImages.contains(post.getId())))
			.toList();
	}

	private Set<Long> getPostIdsWithImages(List<CommunityPost> posts) {
		List<Long> postIds = posts.stream()
			.map(CommunityPost::getId)
			.toList();

		if (postIds.isEmpty()) {
			return Set.of();
		}

		return Set.copyOf(imageRepository.findPostIdsWithImages(postIds));
	}

	private List<CommunityPost> getPopularPosts(Long viewerId, CommunityPostSort sort, Long cursor, Long cursorLikeCount, int limit) {
		LocalDateTime now = LocalDateTime.now();
		List<CommunityPost> candidates = postRepository.findPopularCandidates(viewerId, now.minusHours(24), POPULAR_CANDIDATE_LIMIT);

		if (candidates.size() < limit) {
			Map<Long, CommunityPost> merged = candidates.stream()
				.collect(Collectors.toMap(CommunityPost::getId, Function.identity(), (left, right) -> left,
					LinkedHashMap::new));
			postRepository.findPopularCandidates(viewerId, now.minusDays(7), POPULAR_CANDIDATE_LIMIT)
				.forEach(post -> merged.putIfAbsent(post.getId(), post));
			candidates = List.copyOf(merged.values());
		}

		Comparator<CommunityPost> ranking = sort == CommunityPostSort.RECOMMENDED
			? Comparator.comparingLong(CommunityPost::getLikeCount).reversed()
			: Comparator.comparingDouble((CommunityPost post) -> post.getPopularScore(now)).reversed();
		List<CommunityPost> rankedPosts = candidates.stream()
			.sorted(ranking.thenComparing(CommunityPost::getId, Comparator.reverseOrder()))
			.toList();

		if (cursor == null) {
			return rankedPosts.stream().limit(limit).toList();
		}

		if (sort == CommunityPostSort.RECOMMENDED && cursorLikeCount != null) {
			return rankedPosts.stream()
				.filter(post -> post.getLikeCount() < cursorLikeCount
					|| (post.getLikeCount() == cursorLikeCount && post.getId() < cursor))
				.limit(limit)
				.toList();
		}

		int cursorIndex = -1;
		for (int index = 0; index < rankedPosts.size(); index++) {
			if (rankedPosts.get(index).getId().equals(cursor)) {
				cursorIndex = index;
				break;
			}
		}

		if (cursorIndex < 0) {
			return List.of();
		}

		return rankedPosts.stream()
			.skip(cursorIndex + 1L)
			.limit(limit)
			.toList();
	}

	private int normalizeSize(int size) {
		if (size == 0) {
			return DEFAULT_SIZE;
		}

		if (size < 0 || size > MAX_SIZE) {
			throw new BusinessException(ErrorCode.INVALID_PARAMETER);
		}

		return size;
	}

	private int normalizePopularSize(Integer size, int maxSize) {
		if (size == null || size == 0) {
			return maxSize;
		}

		if (size < 0) {
			throw new BusinessException(ErrorCode.INVALID_PARAMETER);
		}

		return Math.min(size, maxSize);
	}
}
