package com.fridgebot.recipe;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fridgebot.inventory.QuantityUnit;

/**
 * 공공 레시피 DB의 재료 문자열(RCP_PARTS_DTLS)을 줄마다 이름·양·단위로 나눈다 (설계 6.3).
 *
 * <pre>
 * 새우두부계란찜            ← 첫 줄이 레시피 이름이면 건너뜀
 * 연두부 75g(3/4모), 달걀 30g(1/2개)
 * ●양념장 : 간장 1큰술, 설탕 약간   ← "양념장" 묶음
 * </pre>
 *
 * 나누지 못한 줄은 원문만 남긴다. 양은 재고 단위(g, kg, ml, L, 개, 봉, 팩, 묶음)일 때만 숫자로 남기고,
 * 큰술·컵처럼 목록에 없는 단위는 화면에 보여 줄 글자로만 둔다.
 */
public final class IngredientParser {

	/** 양이 숫자가 아닌 말 */
	private static final List<String> VAGUE_AMOUNTS = List.of("약간", "적당량", "적량", "조금", "소량", "넉넉히", "기호에따라",
			"한줌", "한꼬집", "조금씩");

	private static final Map<String, QuantityUnit> UNITS = Map.ofEntries(Map.entry("g", QuantityUnit.G),
			Map.entry("그램", QuantityUnit.G), Map.entry("kg", QuantityUnit.KG), Map.entry("ml", QuantityUnit.ML),
			Map.entry("㎖", QuantityUnit.ML), Map.entry("cc", QuantityUnit.ML), Map.entry("l", QuantityUnit.L),
			Map.entry("리터", QuantityUnit.L), Map.entry("개", QuantityUnit.PIECE), Map.entry("알", QuantityUnit.PIECE),
			Map.entry("봉", QuantityUnit.BAG), Map.entry("봉지", QuantityUnit.BAG), Map.entry("팩", QuantityUnit.PACK),
			Map.entry("묶음", QuantityUnit.BUNCH), Map.entry("단", QuantityUnit.BUNCH));

	/** 끝의 양: 숫자(소수·분수, "1과 1/2" 포함) + 단위 글자 */
	private static final Pattern TRAILING_AMOUNT = Pattern
		.compile("(?<number>\\d+(?:\\.\\d+)?(?:/\\d+)?(?:\\s*(?:과|와)?\\s*\\d+/\\d+)?)\\s*(?<unit>[가-힣a-zA-Z㎖]*)\\s*$");

	/** 묶음 머리: "●양념장 :", "[양념]", "양념장:" */
	private static final Pattern SECTION_HEADER = Pattern
		.compile("^\\s*(?:[●○■□◆◇▶·•\\-]\\s*)?(?:\\[(?<bracket>[^\\]]{1,15})]|(?<colon>[가-힣a-zA-Z ]{1,15})\\s*[:：])\\s*");

	/** 인분 표시: "[2인분]", "(1인분)" */
	private static final Pattern SERVINGS = Pattern.compile("[\\[(]\\s*\\d+\\s*인분\\s*[\\])]");

	private static final int MAX_NAME = 30;

	private static final List<String> GENERIC_SECTIONS = List.of("재료", "주재료", "필수재료");

	private IngredientParser() {
	}

	public static List<IngredientLine> parse(String text, String recipeTitle) {
		List<IngredientLine> lines = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return lines;
		}
		String title = RecipeNames.normalize(recipeTitle);
		String section = null;
		boolean first = true;
		for (String rawLine : text.split("\\R")) {
			String line = SERVINGS.matcher(rawLine).replaceAll(" ").strip();
			if (line.isEmpty()) {
				continue;
			}
			// 첫 줄은 레시피 이름을 다시 적은 경우가 많다
			if (first && RecipeNames.normalize(line).equals(title)) {
				first = false;
				continue;
			}
			first = false;
			Matcher header = SECTION_HEADER.matcher(line);
			if (header.find()) {
				String name = header.group("bracket") != null ? header.group("bracket") : header.group("colon");
				section = sectionName(name);
				line = line.substring(header.end()).strip();
			}
			else if (isBareSection(line)) {
				section = sectionName(line);
				continue;
			}
			for (String item : splitItems(line)) {
				lines.add(parseItem(section, item));
			}
		}
		return lines;
	}

	/** "재료"·"주재료" 같은 일반 이름은 묶음으로 두지 않는다 */
	private static String sectionName(String name) {
		String clean = name.strip();
		return GENERIC_SECTIONS.contains(clean) ? null : clean;
	}

	/** 쉼표·숫자가 없는 짧은 줄은 다음 줄들의 묶음 이름이다 ("고명", "양념장") */
	private static boolean isBareSection(String line) {
		return line.length() <= 8 && !line.contains(",") && !line.matches(".*\\d.*")
				&& VAGUE_AMOUNTS.stream().noneMatch(line::endsWith);
	}

	/** 괄호 안의 쉼표는 나누지 않는다: "두부 150g(1/2모, 부침용)" */
	static List<String> splitItems(String line) {
		List<String> items = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		int depth = 0;
		for (char c : line.toCharArray()) {
			if (c == '(' || c == '[') {
				depth++;
			}
			else if ((c == ')' || c == ']') && depth > 0) {
				depth--;
			}
			if (c == ',' && depth == 0) {
				add(items, current);
				current.setLength(0);
			}
			else {
				current.append(c);
			}
		}
		add(items, current);
		return items;
	}

	private static void add(List<String> items, StringBuilder text) {
		String item = text.toString().strip();
		if (!item.isEmpty()) {
			items.add(item);
		}
	}

	static IngredientLine parseItem(String section, String raw) {
		String rawText = raw.length() > 200 ? raw.substring(0, 200) : raw;
		// 끝의 괄호는 참고 설명이다: "200g(앞다리살)", "75g(3/4모)"
		String body = raw.replaceAll("\\s*\\([^)]*\\)\\s*$", "").replaceAll("^[\\-·•●○*]\\s*", "").strip();
		String name = body;
		String amountText = null;
		BigDecimal quantity = null;
		QuantityUnit unit = null;

		String vague = VAGUE_AMOUNTS.stream()
			.filter(v -> RecipeNames.normalize(body).endsWith(v))
			.findFirst()
			.orElse(null);
		Matcher amount = TRAILING_AMOUNT.matcher(body);
		if (vague != null) {
			amountText = vague;
			name = trimEnd(body, vague);
		}
		else if (amount.find()) {
			if (amount.start() == 0) {
				// 이름 없이 양만 있는 줄 ("200g")
				return new IngredientLine(section, rawText, null, null, null, null);
			}
			name = body.substring(0, amount.start()).strip();
			amountText = body.substring(amount.start()).strip();
			QuantityUnit mapped = UNITS.get(amount.group("unit").toLowerCase(Locale.ROOT));
			BigDecimal number = number(amount.group("number"));
			if (mapped != null && number != null) {
				quantity = number;
				unit = mapped;
			}
		}
		name = name.replaceAll("\\s*\\([^)]*\\)\\s*", " ").strip();
		if (!isName(name)) {
			return new IngredientLine(section, rawText, null, null, null, null);
		}
		return new IngredientLine(section, rawText, name, amountText, quantity, unit);
	}

	/** 띄어쓰기가 섞여 있어도 끝의 말("설탕 약 간")을 떼어 낸다 */
	private static String trimEnd(String text, String suffix) {
		int matched = 0;
		int i = text.length();
		while (i > 0 && matched < suffix.length()) {
			char c = text.charAt(--i);
			if (!Character.isWhitespace(c)) {
				matched++;
			}
		}
		return text.substring(0, i).strip();
	}

	private static boolean isName(String name) {
		return !name.isEmpty() && name.length() <= MAX_NAME && name.matches(".*[가-힣a-zA-Z].*")
				&& !name.matches(".*[:：].*");
	}

	/** "1/2" → 0.5, "1과 1/2" → 1.5, "1.5" → 1.5 */
	static BigDecimal number(String text) {
		String clean = text.replaceAll("[과와]", " ").strip();
		BigDecimal total = BigDecimal.ZERO;
		for (String part : clean.split("\\s+")) {
			if (part.contains("/")) {
				String[] fraction = part.split("/");
				BigDecimal denominator = new BigDecimal(fraction[1]);
				if (denominator.signum() == 0) {
					return null;
				}
				total = total.add(new BigDecimal(fraction[0]).divide(denominator, 2, RoundingMode.HALF_UP));
			}
			else {
				total = total.add(new BigDecimal(part));
			}
		}
		return total.signum() > 0 ? plain(total) : null;
	}

	/** 소수점 뒤 0을 뺀다. 200은 2E+2가 아니라 200으로 */
	static BigDecimal plain(BigDecimal value) {
		BigDecimal stripped = value.stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

}
