package com.scorenow.scorenow_api.domain.user.jwt;

import com.scorenow.scorenow_api.domain.user.repository.RefreshTokenRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserFcmTokenRepository;
import com.scorenow.scorenow_api.domain.user.service.UserReferenceService;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TokenService {
    private final JwtProvider jwtProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserReferenceService userReferenceService;
    private final UserFcmTokenRepository fcmTokens;

    // 로그인시 호출
    public TokenPair createToken(Long userId) {
        var user = userReferenceService.requireActiveUser(userId);
        String accessToken = jwtProvider.createAccessToken(userId, user.currentTokenVersion());
        String refreshToken = jwtProvider.createRefreshToken(userId, user.currentTokenVersion());

        // Redis 저장
        refreshTokenRepository.save(
                userId,
                refreshToken,
                jwtProvider.getRefreshTokenTtlSeconds());
        return new TokenPair(accessToken, refreshToken);
    }

    // RefreshToken 재발급
    public TokenPair reRefreshToken(String refreshToken) {

        if (!jwtProvider.validateToken(refreshToken)) {
            throw new BusinessException(ErrorCode.TOKEN_EXPIRED);
        }

        if (!jwtProvider.isRefreshToken(refreshToken)) {
            throw new BusinessException(ErrorCode.TOKEN_TYPE_MISMATCH);
        }

        Long userId = jwtProvider.getUserId(refreshToken);

        var user = userReferenceService.requireActiveUser(userId);
        if (user.currentTokenVersion() != jwtProvider.getTokenVersion(refreshToken)) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
        if (!refreshTokenRepository.isValid(userId, refreshToken)) {
            refreshTokenRepository.delete(userId);
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }

        return createToken(userId);
    }

    // 로그아웃 시 호출
    @Transactional
    public String logout(Long id) {
        fcmTokens.unregisterAll(id);
        refreshTokenRepository.delete(id);
        return "로그아웃 되었습니다.";
    }
}
