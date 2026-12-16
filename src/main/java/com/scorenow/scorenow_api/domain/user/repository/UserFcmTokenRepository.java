package com.scorenow.scorenow_api.domain.user.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.scorenow.scorenow_api.domain.user.entity.UserFcmToken;

public interface UserFcmTokenRepository extends JpaRepository<UserFcmToken, String> {

	@Modifying
	@Query("delete from UserFcmToken t where t.user.id = :userId and t.token = :token")
	void unregister(Long userId, String token);

	@Modifying
	@Query("delete from UserFcmToken t where t.user.id = :userId")
	void unregisterAll(Long userId);
}
