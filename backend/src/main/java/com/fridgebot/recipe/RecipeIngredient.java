package com.fridgebot.recipe;

import java.math.BigDecimal;

import com.fridgebot.inventory.QuantityUnit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "recipe_ingredients")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecipeIngredient {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "recipe_id")
	private Recipe recipe;

	@Column(nullable = false)
	private int position;

	private String section;

	@Column(nullable = false)
	private String rawText;

	private String name;

	private String normalizedName;

	private String amountText;

	private BigDecimal quantity;

	@Enumerated(EnumType.STRING)
	private QuantityUnit unit;

	RecipeIngredient(Recipe recipe, int position, IngredientLine line) {
		this.recipe = recipe;
		this.position = position;
		this.section = line.section();
		this.rawText = line.rawText();
		this.name = line.name();
		this.normalizedName = line.normalizedName();
		this.amountText = line.amountText();
		this.quantity = line.quantity();
		this.unit = line.unit();
	}

	IngredientLine toLine() {
		return new IngredientLine(section, rawText, name, amountText,
				quantity == null ? null : IngredientParser.plain(quantity), unit);
	}

}
