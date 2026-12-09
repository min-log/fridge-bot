package com.fridgebot.recommend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class CandidateTest {

	@Test
	void expiringIngredientsCountMoreThanOwnedOnesAndMissingOnesCountAgainst() {
		Candidate usesExpiring = new Candidate(1L, "두부조림", 3, List.of("두부"), List.of("두부"), List.of("간장", "파"), 0);
		Candidate manyOwned = new Candidate(2L, "볶음밥", 4, List.of("밥", "계란", "파"), List.of(), List.of("햄"), 0);
		Candidate closer = new Candidate(3L, "볶음밥2", 4, List.of("밥", "계란", "파"), List.of(), List.of("햄"), 0.9);

		assertThat(usesExpiring.score()).isGreaterThan(manyOwned.score());
		assertThat(closer.score()).isGreaterThan(manyOwned.score());
	}

	@Test
	void ruleReasonNamesWhatItUsesWithTheRightParticle() {
		assertThat(new Candidate(1L, "국", 3, List.of("두부", "대파"), List.of("두부", "대파"), List.of(), 0).ruleReason())
			.isEqualTo("두부·대파를 먼저 쓸 수 있어요. 재료가 다 있어요.");
		assertThat(new Candidate(1L, "볶음", 4, List.of("양배추"), List.of(), List.of("햄", "밥"), 0).ruleReason())
			.isEqualTo("양배추를 쓸 수 있어요. 2개만 더 있으면 돼요.");
		assertThat(Candidate.object("감자")).isEqualTo("를");
		assertThat(Candidate.object("양파")).isEqualTo("를");
		assertThat(Candidate.object("당근")).isEqualTo("을");
	}

}
