package com.scorenow.scorenow_api.domain.user.entity;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.scorenow.scorenow_api.global.entity.BaseEntity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_blocks",
	uniqueConstraints = @UniqueConstraint(name = "uk_user_blocks_pair", columnNames = {"blocker_id", "blocked_id"}),
	indexes = {
		@Index(name = "idx_user_blocks_page", columnList = "blocker_id, id"),
		@Index(name = "idx_user_blocks_sender", columnList = "blocked_id, blocker_id")
	})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserBlock extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "blocker_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User blocker;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "blocked_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User blocked;

	public UserBlock(User blocker, User blocked) {
		this.blocker = blocker;
		this.blocked = blocked;
	}
}
