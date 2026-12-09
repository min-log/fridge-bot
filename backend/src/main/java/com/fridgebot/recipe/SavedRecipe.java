package com.fridgebot.recipe;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** 가구가 찜한 레시피 하나 (설계 2.9) */
@Entity
@Table(name = "saved_recipes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SavedRecipe {

	@EmbeddedId
	private Key id;

	private Long savedBy;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	public SavedRecipe(Long householdId, Long recipeId, Long savedBy) {
		this.id = new Key(householdId, recipeId);
		this.savedBy = savedBy;
	}

	@Embeddable
	@Getter
	@EqualsAndHashCode
	@NoArgsConstructor(access = AccessLevel.PROTECTED)
	public static class Key implements Serializable {

		private Long householdId;

		private Long recipeId;

		public Key(Long householdId, Long recipeId) {
			this.householdId = householdId;
			this.recipeId = recipeId;
		}

	}

}
