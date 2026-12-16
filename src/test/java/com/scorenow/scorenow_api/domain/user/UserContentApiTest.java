package com.scorenow.scorenow_api.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.admin.forbiddenword.ForbiddenWord;
import com.scorenow.scorenow_api.domain.chat.entity.ChatMessage;
import com.scorenow.scorenow_api.domain.community.entity.CommunityCategory;
import com.scorenow.scorenow_api.domain.community.entity.CommunityComment;
import com.scorenow.scorenow_api.domain.community.entity.CommunityPost;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.jwt.JwtProvider;
import com.scorenow.scorenow_api.domain.user.repository.RefreshTokenRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserFcmTokenRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserContentApiTest {

	private static final String POSTS = "/api/v1/community/posts";
	private static final String BLOCK = "/api/v1/users/{id}/block";
	private static final String BLOCKS = "/api/v1/users/me/blocks";
	private static final String PROFILE = "/api/v1/auth/profile";
	private static final String TOKENS = "/api/v1/users/me/fcm-tokens";

	@Autowired MockMvc mvc;
	@Autowired ObjectMapper mapper;
	@Autowired EntityManager em;
	@Autowired JwtProvider jwt;
	@Autowired UserFcmTokenRepository tokens;
	@MockBean RefreshTokenRepository refreshTokens;

	private User viewer;
	private User author;
	private String auth;

	@BeforeEach
	void setUp() {
		viewer = user("viewer");
		author = user("author");
		auth = bearer(viewer);
	}

	@Test
	void block_is_private_idempotent_and_paged() throws Exception {
		mvc.perform(post(BLOCK, author.getId())).andExpect(status().isUnauthorized());
		mvc.perform(get(BLOCKS)).andExpect(status().isUnauthorized());
		mvc.perform(delete(BLOCK, author.getId())).andExpect(status().isUnauthorized());
		mvc.perform(post(BLOCK, viewer.getId()).header("Authorization", auth))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("U006"));
		block(author);
		block(author);
		User other = user("other");
		block(other);
		String first = mvc.perform(get(BLOCKS + "?size=1").header("Authorization", auth))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.hasNext").value(true))
			.andExpect(jsonPath("$.data.blocks[0].userId").value(other.getId()))
			.andExpect(jsonPath("$.data.blocks[0].socialId").doesNotExist())
			.andReturn().getResponse().getContentAsString();
		long cursor = mapper.readTree(first).at("/data/nextCursor").longValue();
		mvc.perform(get(BLOCKS + "?cursor={cursor}&size=1", cursor).header("Authorization", auth))
			.andExpect(jsonPath("$.data.blocks[0].userId").value(author.getId()))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		mvc.perform(get(BLOCKS).header("Authorization", bearer(author)))
			.andExpect(jsonPath("$.data.blocks").isEmpty());
	}

	@Test
	void block_filters_before_paging_and_does_not_hide_viewer_from_author() throws Exception {
		CommunityPost older = postBy(viewer);
		CommunityPost visible = postBy(viewer);
		CommunityPost hidden = postBy(author);
		em.persist(CommunityComment.create(visible, viewer, null, "shown"));
		em.persist(CommunityComment.create(visible, author, null, "hidden"));
		Match match = Match.builder().apiMatchId("game").build();
		em.persist(match);
		em.persist(ChatMessage.create(match, viewer, "shown"));
		em.persist(ChatMessage.create(match, author, "hidden"));
		block(author);
		em.flush();
		em.clear();

		mvc.perform(get(POSTS + "?size=1").header("Authorization", auth))
			.andExpect(jsonPath("$.data.posts[0].id").value(visible.getId()))
			.andExpect(jsonPath("$.data.posts[0].authorId").value(viewer.getId()))
			.andExpect(jsonPath("$.data.hasNext").value(true));
		mvc.perform(get(POSTS + "?size=1&cursor={cursor}", visible.getId()).header("Authorization", auth))
			.andExpect(jsonPath("$.data.posts[0].id").value(older.getId()))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		for (String path : new String[]{"/popular-rolling", "/popular-top"}) {
			mvc.perform(get(POSTS + path).header("Authorization", auth))
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0].authorId").value(viewer.getId()));
		}
		mvc.perform(get(POSTS + "?boardType=POPULAR").header("Authorization", auth))
			.andExpect(jsonPath("$.data.posts.length()").value(2));
		mvc.perform(get(POSTS + "/{id}", hidden.getId()).header("Authorization", auth))
			.andExpect(status().isNotFound());
		assertThat(em.find(CommunityPost.class, hidden.getId()).getViewCount()).isZero();
		mvc.perform(get(POSTS + "/{id}/comments", hidden.getId()).header("Authorization", auth))
			.andExpect(status().isNotFound());
		mvc.perform(get(POSTS + "/{id}/comments?size=1", visible.getId()).header("Authorization", auth))
			.andExpect(jsonPath("$.data.comments[0].content").value("shown"))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		mvc.perform(get(POSTS + "/{id}/comments?sort=RECOMMENDED&size=1", visible.getId()).header("Authorization", auth))
			.andExpect(jsonPath("$.data.comments[0].content").value("shown"))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		mvc.perform(get("/api/v1/chat/{id}/history?size=1", match.getId()).header("Authorization", auth))
			.andExpect(jsonPath("$.data.messages[0].senderId").value(viewer.getId()))
			.andExpect(jsonPath("$.data.hasNext").value(false));
		mvc.perform(get(POSTS + "/{id}", visible.getId()).header("Authorization", bearer(author)))
			.andExpect(status().isOk());
		mvc.perform(get(POSTS)).andExpect(jsonPath("$.data.posts.length()").value(3));
		for (String sort : new String[]{"LATEST", "RECOMMENDED"}) {
			mvc.perform(get(POSTS + "/{id}/comments?sort={sort}", visible.getId(), sort))
				.andExpect(jsonPath("$.data.comments.length()").value(2));
		}
		mvc.perform(get("/api/v1/chat/{id}/history", match.getId()))
			.andExpect(jsonPath("$.data.messages.length()").value(2));
		mvc.perform(delete(BLOCK, author.getId()).header("Authorization", auth)).andExpect(status().isOk());
		mvc.perform(delete(BLOCK, author.getId()).header("Authorization", auth)).andExpect(status().isOk());
		mvc.perform(get(POSTS + "/{id}", hidden.getId()).header("Authorization", auth))
			.andExpect(status().isOk());
	}

	@Test
	void cannot_reply_or_react_to_hidden_comments_by_id() throws Exception {
		CommunityPost visible = postBy(viewer);
		CommunityComment hidden = CommunityComment.create(visible, author, null, "hidden");
		CommunityComment hiddenByPost = CommunityComment.create(postBy(author), viewer, null, "reply");
		em.persist(hidden);
		em.persist(hiddenByPost);
		block(author);
		for (CommunityComment comment : new CommunityComment[]{hidden, hiddenByPost}) {
			mvc.perform(put("/api/v1/community/comments/{id}/reaction", comment.getId())
				.header("Authorization", auth).contentType(APPLICATION_JSON).content("{\"liked\":true}"))
				.andExpect(status().isNotFound());
		}
		mvc.perform(post(POSTS + "/{id}/comments", visible.getId()).header("Authorization", auth)
			.contentType(APPLICATION_JSON).content("{\"content\":\"reply\",\"parentCommentId\":" + hidden.getId() + "}"))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("CO003"));
	}

	@Test
	void profile_patch_preserves_omitted_fields_and_updates_chat_history() throws Exception {
		Match match = Match.builder().apiMatchId("game").build();
		em.persist(match);
		em.persist(ChatMessage.create(match, viewer, "hello"));
		mvc.perform(patch(PROFILE).contentType(APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
		mvc.perform(patch(PROFILE).header("Authorization", auth).contentType(APPLICATION_JSON)
			.content("""
				{"profileImageUrl":"https://cdn.example/avatar","bannerImageUrl":"https://cdn.example/banner"}
				""")).andExpect(status().isOk());
		em.flush();
		em.clear();
		mvc.perform(get("/api/v1/chat/{id}/history", match.getId()))
			.andExpect(jsonPath("$.data.messages[0].profileImageUrl").value("https://cdn.example/avatar"));
		mvc.perform(patch(PROFILE).header("Authorization", auth).contentType(APPLICATION_JSON)
			.content("{\"profileImageUrl\":null}")).andExpect(status().isOk());
		em.flush();
		em.clear();
		mvc.perform(get(PROFILE).header("Authorization", auth))
			.andExpect(jsonPath("$.data.bannerImageUrl").value("https://cdn.example/banner"))
			.andExpect(jsonPath("$.data.profileImageUrl").isEmpty());
		mvc.perform(patch(PROFILE).header("Authorization", auth).contentType(APPLICATION_JSON)
			.content("{\"bannerImageUrl\":\"javascript:bad\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void device_token_moves_with_the_device_and_is_removed_on_logout() throws Exception {
		String body = "{\"platform\":\"IOS\",\"token\":\"device-token\"}";
		mvc.perform(put(TOKENS).contentType(APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
		for (String login : new String[]{auth, auth, bearer(author)}) {
			mvc.perform(put(TOKENS).header("Authorization", login).contentType(APPLICATION_JSON).content(body))
				.andExpect(status().isOk());
		}
		mvc.perform(delete(TOKENS).header("Authorization", auth).contentType(APPLICATION_JSON)
			.content("{\"token\":\"device-token\"}")).andExpect(status().isOk());
		em.flush();
		em.clear();
		assertThat(tokens.findById("device-token").orElseThrow().getUser().getId()).isEqualTo(author.getId());
		mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer(author))).andExpect(status().isOk());
		assertThat(tokens.existsById("device-token")).isFalse();
	}

	@Test
	void masks_prohibited_content_on_creation_edit_and_reply() throws Exception {
		em.persist(new ForbiddenWord("시발", "***"));
		em.persist(new ForbiddenWord("개새끼", "***"));
		em.persist(new ForbiddenWord("fuck", "***"));
		String result = mvc.perform(post(POSTS).header("Authorization", auth).contentType(APPLICATION_JSON)
			.content("{\"category\":\"SOCCER\",\"title\":\"시. 발 제목\",\"content\":\"본문\"}"))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		long id = mapper.readTree(result).get("data").longValue();
		mvc.perform(get(POSTS + "/{id}", id)).andExpect(jsonPath("$.data.title").value("*** 제목"));
		mvc.perform(patch(POSTS + "/{id}", id).header("Authorization", auth).contentType(APPLICATION_JSON)
			.content("{\"category\":\"SOCCER\",\"title\":\"제목\",\"content\":\"개새끼\"}"))
			.andExpect(status().isOk());
		mvc.perform(get(POSTS + "/{id}", id)).andExpect(jsonPath("$.data.content").value("***"));
		mvc.perform(post(POSTS + "/{id}/comments", id).header("Authorization", auth)
			.contentType(APPLICATION_JSON).content("{\"content\":\"ＦuＣＫ\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.content").value("***"));
	}

	private User user(String name) {
		User user = User.builder().provider("test").socialId(name).nickname(name).status(UserStatus.ACTIVE).build();
		em.persist(user);
		return user;
	}

	private String bearer(User user) {
		return "Bearer " + jwt.createAccessToken(user.getId(), user.currentTokenVersion());
	}

	private void block(User target) throws Exception {
		mvc.perform(post(BLOCK, target.getId()).header("Authorization", auth)).andExpect(status().isOk());
	}

	private CommunityPost postBy(User user) {
		CommunityPost post = CommunityPost.create(user, CommunityCategory.SOCCER, "공격의 시발점", "경기 후기");
		em.persist(post);
		return post;
	}
}
