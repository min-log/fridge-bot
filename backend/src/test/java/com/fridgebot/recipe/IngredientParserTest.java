package com.fridgebot.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import com.fridgebot.inventory.QuantityUnit;
import org.junit.jupiter.api.Test;

/** 입력은 공공 레시피 DB(RCP_PARTS_DTLS)에서 볼 수 있는 형식을 본떠 쓴 예시다 */
class IngredientParserTest {

	@Test
	void splitsNameAmountAndStockUnit() {
		assertThat(IngredientParser.parseItem(null, "연두부 75g(3/4모)"))
			.isEqualTo(new IngredientLine(null, "연두부 75g(3/4모)", "연두부", "75g", new BigDecimal("75"), QuantityUnit.G));
		assertThat(IngredientParser.parseItem(null, "달걀 1/2개"))
			.isEqualTo(new IngredientLine(null, "달걀 1/2개", "달걀", "1/2개", new BigDecimal("0.5"), QuantityUnit.PIECE));
		assertThat(IngredientParser.parseItem(null, "우유 1.5L").unit()).isEqualTo(QuantityUnit.L);
		assertThat(IngredientParser.parseItem(null, "물 200ml").quantity()).isEqualByComparingTo("200");
		assertThat(IngredientParser.parseItem(null, "시금치 1단").unit()).isEqualTo(QuantityUnit.BUNCH);
		assertThat(IngredientParser.parseItem(null, "밀가루 1과 1/2kg").quantity()).isEqualByComparingTo("1.5");
	}

	@Test
	void keepsSpoonAndCupAsTextOnly() {
		IngredientLine soy = IngredientParser.parseItem("양념장", "간장 1큰술");

		assertThat(soy).isEqualTo(new IngredientLine("양념장", "간장 1큰술", "간장", "1큰술", null, null));
		assertThat(IngredientParser.parseItem(null, "설탕 1/2컵").amountText()).isEqualTo("1/2컵");
	}

	@Test
	void vagueAmountsAndNoAmount() {
		assertThat(IngredientParser.parseItem(null, "소금 약간"))
			.isEqualTo(new IngredientLine(null, "소금 약간", "소금", "약간", null, null));
		assertThat(IngredientParser.parseItem(null, "후춧가루 적당량").name()).isEqualTo("후춧가루");
		assertThat(IngredientParser.parseItem(null, "참기름").name()).isEqualTo("참기름");
		assertThat(IngredientParser.parseItem(null, "참기름").amountText()).isNull();
	}

	@Test
	void parenthesesInNameAreDropped() {
		assertThat(IngredientParser.parseItem(null, "돼지고기(앞다리살) 200g").name()).isEqualTo("돼지고기");
		assertThat(IngredientParser.parseItem(null, "돼지고기 200g(앞다리살)").name()).isEqualTo("돼지고기");
	}

	@Test
	void unparsableItemKeepsRawTextOnly() {
		IngredientLine line = IngredientParser.parseItem(null, "200g");

		assertThat(line.hasName()).isFalse();
		assertThat(line.rawText()).isEqualTo("200g");
		assertThat(IngredientParser.parseItem(null, "가".repeat(31) + " 10g").hasName()).isFalse();
	}

	@Test
	void parsesWholeTextWithTitleLineSectionsAndCommasInParentheses() {
		String text = """
				새우두부계란찜
				[2인분] 연두부 75g(3/4모), 칵테일새우 20g(5마리), 두부 150g(1/2모, 부침용)
				고명
				시금치 10g(3줄기)
				●양념장 : 간장 1큰술, 설탕 약간
				재료 : 대파 1/2개""";

		List<IngredientLine> lines = IngredientParser.parse(text, "새우 두부 계란찜");

		assertThat(lines).extracting(IngredientLine::name)
			.containsExactly("연두부", "칵테일새우", "두부", "시금치", "간장", "설탕", "대파");
		assertThat(lines).extracting(IngredientLine::section)
			.containsExactly(null, null, null, "고명", "양념장", "양념장", null);
		assertThat(lines.get(2).rawText()).isEqualTo("두부 150g(1/2모, 부침용)");
	}

	@Test
	void emptyText() {
		assertThat(IngredientParser.parse(null, "x")).isEmpty();
		assertThat(IngredientParser.parse("  \n ", "x")).isEmpty();
	}

	@Test
	void ownedMatchesExactSynonymAndModifiedNames() {
		Set<String> owned = RecipeNames.owned(List.of("계란", "마늘", "간장", "파", "두 부"));

		assertThat(RecipeNames.isOwned("달걀", owned)).isTrue();
		assertThat(RecipeNames.isOwned("다진마늘", owned)).isTrue();
		assertThat(RecipeNames.isOwned("진간장", owned)).isTrue();
		assertThat(RecipeNames.isOwned("두부", owned)).isTrue();
		assertThat(RecipeNames.isOwned("파", owned)).isTrue();
		// 한 글자 재고 이름은 끝이 같아도 다른 재료다
		assertThat(RecipeNames.isOwned("양파", owned)).isFalse();
		assertThat(RecipeNames.isOwned("고추장", owned)).isFalse();
		assertThat(RecipeNames.isOwned(null, owned)).isFalse();
	}

}
