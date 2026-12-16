package com.scorenow.scorenow_api.domain.user.entity;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.global.entity.BaseEntity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_favorite_matches",
	uniqueConstraints = @UniqueConstraint(name = "uk_favorite_user_match", columnNames = {"user_id", "match_id"}),
	indexes = {
		@Index(name = "idx_favorite_user_page", columnList = "user_id, id"),
		@Index(name = "idx_favorite_match_user", columnList = "match_id, user_id")
	})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FavoriteMatch extends BaseEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "match_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private Match match;

	public FavoriteMatch(User user, Match match) {
		this.user = user;
		this.match = match;
	}
}
