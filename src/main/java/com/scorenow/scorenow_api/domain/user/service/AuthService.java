package com.scorenow.scorenow_api.domain.user.service;

import com.scorenow.scorenow_api.domain.user.dto.*;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.entity.UserLoginHistory;
import com.scorenow.scorenow_api.domain.user.enums.NicknameGenerator;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.jwt.TokenPair;
import com.scorenow.scorenow_api.domain.user.jwt.TokenService;
import com.scorenow.scorenow_api.domain.user.repository.UserLoginHistoryRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import com.scorenow.scorenow_api.external.social.SocialLoginVerifier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.sql.SQLException;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.dao.DataIntegrityViolationException;

@Service
@Slf4j
@RequiredArgsConstructor
public class AuthService {
        private final UserRepository userRepository;
        private final GeoService geoService;
        private final TokenService tokenService;
        private final SocialLoginVerifier socialLoginVerifier;
        private final UserReferenceService userReferenceService;
        private final NicknameGenerator nicknameGenerator;
        private final UserLoginHistoryRepository userLoginHistoryRepository;

        private static final long NICKNAME_CHANGE_RESTRICTION_DAYS = 60;

        /**
         * 로그인 API
         * 
         * @param request
         * @return
         */
        @Transactional
        public SocialLoginDto socialLogin(SocialLoginRequestDto request, HttpServletRequest httpRequest) {
                return socialLogin(request, httpRequest, false);
        }

        @Transactional
        public SocialLoginDto retryExistingSocialLogin(SocialLoginRequestDto request, HttpServletRequest httpRequest) {
                return socialLogin(request, httpRequest, true);
        }

        private SocialLoginDto socialLogin(SocialLoginRequestDto request, HttpServletRequest httpRequest, boolean existingOnly) {

                SocialLoginVerifier.VerifiedUser identity = socialLoginVerifier.verify(request);

                // ip 가져오기
                String ip = extractTrustedClientIp(httpRequest);
                // ip -> 국가 변환
                String country = geoService.getCountryFromIp(ip);

                User user = userRepository
                                .findIdByProviderAndSocialId(identity.provider(), identity.socialId())
                                .flatMap(userRepository::findByIdForUpdate)
                                .orElse(null);

                // A scaled-to-zero server may not have run the scheduled expiry yet.
                if (user != null) user.expireBan(LocalDateTime.now(ZoneOffset.UTC));
                if (user == null && existingOnly) throw new SocialIdentityAbsent();

                boolean isNewUser = false;
                // 신규 사용자 생성
                if (user == null) {
                        user = User.builder()
                                        .provider(identity.provider())
                                        .socialId(identity.socialId())
                                        .name(StringUtils.hasText(identity.name()) ? identity.name() : request.getName())
                                        .countryCode(country)
                                        .nickname(nicknameGenerator.generateUnique()) // 닉네임 디폴트 : 랜덤이름생성
                                        .warningCnt(0)
                                        .status(UserStatus.ACTIVE)
                                        .build();

                        try {
                                userRepository.saveAndFlush(user);
                        } catch (DataIntegrityViolationException failure) {
                                if (isDuplicateKey(failure)) throw new ConcurrentSocialRegistration(failure);
                                throw failure;
                        }
                        isNewUser = true;
                } else if (user.getStatus() == UserStatus.DELETED) {
                        if (user.getDeletedAt() == null) {
                                throw new BusinessException(ErrorCode.REJOIN_RESTRICTED);
                        }

                        long daysSince = ChronoUnit.DAYS.between(user.getDeletedAt(), LocalDateTime.now());

                        if (daysSince < 14) {
                                throw new BusinessException(ErrorCode.REJOIN_RESTRICTED, "탈퇴 후 14일 이후 재가입 가능합니다.");
                        }

                        // 탈퇴 후 재가입시 상태복구
                        user.updateStatus(UserStatus.ACTIVE);
                        user.setDeletedAt(null);
                        user.updateLoginCountry(country);
                        isNewUser = true; // 재가입이므로 신규 처리
                } else {
                        if (user.getStatus() != UserStatus.ACTIVE) {
                                throw new BusinessException(ErrorCode.USER_INACTIVE);
                        }
                        user.updateLoginCountry(country);
                }
                // JWT 발급
                TokenPair tokens = tokenService.createToken(user.getId());

                UserLoginHistory history = UserLoginHistory.builder()
                                .user(user)
                                .countryCode(country)
                                .ipAddress(ip)
                                .build();

                userLoginHistoryRepository.save(history);

                UserDto userDto = UserDto.from(user);

                return SocialLoginDto.builder()
                                .accessToken(tokens.getAccessToken())
                                .refreshToken(tokens.getRefreshToken())
                                .isNewUser(isNewUser)
                                .user(userDto)
                                .build();
        }

        public static class ConcurrentSocialRegistration extends RuntimeException {
                private final DataIntegrityViolationException originalFailure;
                public ConcurrentSocialRegistration(DataIntegrityViolationException failure) { originalFailure = failure; }
                public DataIntegrityViolationException originalFailure() { return originalFailure; }
        }

        public static class SocialIdentityAbsent extends RuntimeException { }

        private static boolean isDuplicateKey(Throwable failure) {
                for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                        if (cause instanceof SQLException sql && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()))) return true;
                }
                return false;
        }

        /**
         * 닉네임 설정 API
         * 
         * @param request
         * @return
         */
        @Transactional
        public RegisterNicknameDto registerNickname(Long id, RegisterNicknameRequestDto request) {
                User user = userReferenceService.requireActiveUser(id);
                String nickname = request.getNickname() == null ? "" : request.getNickname().trim();
                if (!StringUtils.hasText(nickname) || nickname.length() > 255
                                || !nickname.matches(RegisterNicknameRequestDto.NICKNAME_PATTERN)) {
                        throw new BusinessException(ErrorCode.INVALID_PARAMETER, "닉네임은 1~8자로 입력해 주세요.");
                }

                // 60일 변경 제한 체크
                if (user.getNicknameUpdateAt() != null) {
                        LocalDateTime nextChangeDate = user.getNicknameUpdateAt().plusDays(NICKNAME_CHANGE_RESTRICTION_DAYS);

                        if (LocalDateTime.now().isBefore(nextChangeDate)) {
                                throw new BusinessException(ErrorCode.NICKNAME_RESTRICTED);
                        }
                }

                // 닉네임 중복체크
                if (userRepository.existsByNickname(nickname)) {
                        throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
                }
            
                user.changeNickname(nickname);

                UserDto userDto = UserDto.from(user);

                return RegisterNicknameDto.builder()
                                .user(userDto)
                                .newNickname(user.getNickname())
                                .build();
        }

        /**
         * 사용자 프로필 조회 API
         * 
         * @param id
         * @return
         */
        public UserDto getProfile(Long id) {
                return UserDto.from(userReferenceService.requireActiveUser(id));
        }

        @Transactional
        public UserDto updateProfile(Long id, UpdateProfileRequestDto request) {
                if (!request.hasProfileImageUrl() && !request.hasBannerImageUrl()) {
                        throw new BusinessException(ErrorCode.INVALID_PARAMETER, "변경할 이미지 항목을 지정해 주세요.");
                }
                validateImageUrl(request.getProfileImageUrl());
                validateImageUrl(request.getBannerImageUrl());
                User user = userReferenceService.requireActiveUser(id);
                if (request.hasProfileImageUrl()) {
                        user.setProfileImageUrl(request.getProfileImageUrl());
                }
                if (request.hasBannerImageUrl()) {
                        user.setBannerImageUrl(request.getBannerImageUrl());
                }
                return UserDto.from(user);
        }

        private void validateImageUrl(String value) {
                if (value == null) {
                        return;
                }
                if (value.length() <= 2048) {
                        try {
                                URI url = new URI(value);
                                if (("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))
                                                && url.getHost() != null && url.getUserInfo() == null && url.getPort() <= 65535) {
                                        return;
                                }
                        } catch (URISyntaxException ignored) {
                                // URI 파싱 실패도 동일한 입력 오류로 응답한다.
                        }
                }
                throw new BusinessException(ErrorCode.INVALID_PARAMETER, "올바른 이미지 URL을 입력해 주세요.");
        }

        /**
         * 사용자 탈퇴 API
         * 
         * @param id
         */
        @Transactional
        public String deactivate(Long id) {
                User user = userReferenceService.requireActiveUser(id);

                user.withdraw(); // deletedAt,status 세팅
                userRepository.save(user);
                tokenService.logout(id);
                return "탈퇴 되었습니다.";
        }

        /**
         * ip return 메서드
         */
        private String extractTrustedClientIp(HttpServletRequest request) {
                String forwarded = request.getHeader("X-Forwarded-For");
                if (StringUtils.hasText(forwarded)) {
                        return forwarded.split(",")[0].trim(); // 첫 번째 IP만 사용
                }
                return request.getRemoteAddr();
        }

        /**
         * refresh토큰 갱신
         * 
         * @param refreshToken
         * @return
         */
        @Transactional
        public TokenResponseDto refresh(String refreshToken) {
                TokenPair tokens = tokenService.reRefreshToken(refreshToken);

                return TokenResponseDto.builder()
                                .accessToken(tokens.getAccessToken())
                                .refreshToken(tokens.getRefreshToken())
                                .build();
        }
}
