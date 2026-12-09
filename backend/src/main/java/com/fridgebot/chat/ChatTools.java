package com.fridgebot.chat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fridgebot.inventory.ItemCategory;
import com.fridgebot.inventory.QuantityUnit;
import com.fridgebot.inventory.StorageLocation;
import com.fridgebot.recipe.RecipeNames;
import com.fridgebot.recipe.RecipeService;
import com.fridgebot.recipe.RecipeViews;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.stereotype.Component;

/**
 * 대화형 질의의 도구 (설계 2.5, 6.2). 모두 조회만 하고, 재고를 바꾸는 것은 제안({@link ChatViews.Action})만 만든다.
 * 가구는 인자로 받지 않고 {@link ChatContext}에서 꺼낸다: 모델이 다른 가구를 고를 방법이 없다.
 * 도구 안의 예외는 Spring AI가 오류 글로 바꿔 모델에 돌려주고 모델이 답을 이어 간다
 */
@Component
@RequiredArgsConstructor
class ChatTools {

	static final int MAX_ITEMS = 30;

	static final int MAX_EXPIRING_DAYS = 30;

	static final int MAX_SPENDING_DAYS = 366;

	static final int MAX_RECIPES = 5;

	private final ChatQueries queries;

	private final RecipeService recipeService;

	private volatile ToolCallback[] callbacks;

	/** 도구 이름들 (글로 쓴 도구 호출을 알아볼 때) */
	Set<String> names() {
		return callbacks().stream()
			.map(c -> c.getToolDefinition().name())
			.collect(Collectors.toUnmodifiableSet());
	}

	/** 이 클래스의 @Tool 메서드들 */
	List<ToolCallback> callbacks() {
		if (callbacks == null) {
			callbacks = MethodToolCallbackProvider.builder().toolObjects(this).build().getToolCallbacks();
		}
		return List.of(callbacks);
	}

	@Tool(description = "냉장고(우리 집) 재고에서 재료를 이름으로 찾는다. 남은 양, 보관 위치, 유통기한, 남은 날을 준다. 이름을 비우면 남은 재고 전부(최대 30개)")
	public Inventory searchInventory(@ToolParam(description = "재료 이름. 예: 계란, 우유. 전부 보려면 빈 문자열",
			required = false) String name, ToolContext toolContext) {
		ChatContext context = ChatContext.from(toolContext);
		context.countToolCall();
		List<ChatQueries.Item> found = matching(context.householdId(), name);
		return new Inventory(context.today(), found.size(),
				found.stream().limit(MAX_ITEMS).map(i -> info(i, context.today())).toList());
	}

	@Tool(description = "유통기한이 오늘부터 days일 안에 끝나는(이미 지난 것 포함) 재고를 유통기한이 가까운 순서로 준다. 먼저 먹을 것, 버려야 할 것을 물을 때")
	public Expiring listExpiringItems(@ToolParam(description = "며칠 안. 0이면 오늘까지, 최대 30") Integer days,
			ToolContext toolContext) {
		ChatContext context = ChatContext.from(toolContext);
		context.countToolCall();
		int within = days == null ? 3 : Math.clamp(days, 0, MAX_EXPIRING_DAYS);
		LocalDate until = context.today().plusDays(within);
		List<ItemInfo> items = queries.items(context.householdId())
			.stream()
			.filter(i -> i.expiresOn() != null && !i.expiresOn().isAfter(until))
			.map(i -> info(i, context.today()))
			.limit(MAX_ITEMS)
			.toList();
		return new Expiring(context.today(), within, items);
	}

	@Tool(description = "확정한 영수증 기준 식비를 기간으로 합한다. 합계, 영수증 수, 분류별 금액(큰 순)을 준다. 기간은 최대 1년")
	public SpendingSummary getSpendingSummary(@ToolParam(description = "시작일 YYYY-MM-DD (그날 포함)") String from,
			@ToolParam(description = "끝일 YYYY-MM-DD (그날 포함)") String to,
			@ToolParam(description = "분류 하나만 볼 때: VEGETABLE, FRUIT, MEAT, SEAFOOD, EGG, DAIRY, TOFU_BEAN, PROCESSED, SIDE_DISH, SAUCE, GRAIN, BEVERAGE, FROZEN_FOOD, ETC. 전체면 비움",
					required = false) String category,
			ToolContext toolContext) {
		ChatContext context = ChatContext.from(toolContext);
		context.countToolCall();
		LocalDate start = date(from, "from");
		LocalDate end = date(to, "to");
		if (end.isBefore(start)) {
			throw new IllegalArgumentException("끝일이 시작일보다 앞이에요");
		}
		if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_SPENDING_DAYS) {
			throw new IllegalArgumentException("기간은 1년까지만 볼 수 있어요");
		}
		ItemCategory only = category(category);
		ChatQueries.Spending spending = queries.spending(context.householdId(), start, end);
		List<CategoryAmount> categories = spending.byCategory()
			.entrySet()
			.stream()
			.filter(e -> only == null || e.getKey() == only)
			.sorted(Map.Entry.<ItemCategory, BigDecimal>comparingByValue().reversed())
			.map(e -> new CategoryAmount(label(e.getKey()), e.getValue()))
			.toList();
		BigDecimal total = only == null ? spending.total()
				: categories.stream().map(CategoryAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
		return new SpendingSummary(start, end, only == null ? "전체" : label(only), spending.receiptCount(), total,
				categories);
	}

	@Tool(description = "재료가 모두 들어간 우리 레시피를 찾는다 (최대 5개, 냉장고에 있는 재료가 많은 것 먼저). 다 든 것이 없으면 하나라도 든 것. 찾은 레시피는 화면에 카드로 보인다")
	public List<String> findRecipes(@ToolParam(description = "재료 이름들, 쉼표로. 예: 바나나 또는 두부,대파") String ingredients,
			ToolContext toolContext) {
		ChatContext context = ChatContext.from(toolContext);
		context.countToolCall();
		List<String> names = ingredients == null ? List.of()
				: Arrays.stream(ingredients.split("[,，/]")).map(String::strip).filter(n -> !n.isEmpty()).toList();
		if (names.isEmpty()) {
			throw new IllegalArgumentException("재료 이름이 필요해요");
		}
		List<RecipeViews.Summary> found = recipeService.usingAllIngredients(context.householdId(),
				names.stream().map(List::of).toList(), MAX_RECIPES);
		if (found.isEmpty()) {
			found = recipeService.usingAnyIngredient(context.householdId(), names, MAX_RECIPES);
		}
		return showRecipes(context, found, String.join(", ", names) + "이(가) 들어간 우리 레시피는 없어요");
	}

	/** 찾은 레시피를 화면 카드로 두고, 모델에 줄 짧은 설명을 돌려준다 */
	static List<String> showRecipes(ChatContext context, List<RecipeViews.Summary> found, String whenEmpty) {
		context.showRecipes(found.stream()
			.map(r -> new ChatViews.RecipeCard(r.id(), r.title(), r.ingredientCount(), r.ownedCount()))
			.toList());
		if (found.isEmpty()) {
			return List.of(whenEmpty);
		}
		return found.stream()
			.map(r -> r.title() + " (재료 " + r.ingredientCount() + "개 중 " + r.ownedCount() + "개가 냉장고에 있음)")
			.toList();
	}

	/** 질문에 재료가 없을 때 레시피를 찾을 재료: 유통기한 가까운 것부터 10개 */
	List<String> fridgeNames(Long householdId) {
		return queries.items(householdId).stream().map(ChatQueries.Item::name).distinct().limit(10).toList();
	}

	/** 지시문에 넣는 지금 냉장고 (유통기한 가까운 순, 최대 40개) */
	String fridgeSnapshot(Long householdId, LocalDate today) {
		List<ChatQueries.Item> items = queries.items(householdId);
		if (items.isEmpty()) {
			return "(비어 있음)";
		}
		StringBuilder text = new StringBuilder();
		items.stream().limit(40).map(i -> info(i, today)).forEach(i -> text.append("- ")
			.append(i.name())
			.append(" ")
			.append(i.quantity())
			.append(", ")
			.append(i.location())
			.append(i.expiresOn() == null ? "" : ", 유통기한 " + i.expiresOn() + " (" + daysLabel(i.daysLeft()) + ")")
			.append("\n"));
		return text.toString();
	}

	private static String daysLabel(long daysLeft) {
		return daysLeft < 0 ? (-daysLeft) + "일 지남" : daysLeft == 0 ? "오늘까지" : daysLeft + "일 남음";
	}

	@Tool(description = "사용자가 재료를 먹었다·썼다고 할 때 재고에서 빼는 '제안'을 만든다. 재고는 바로 바뀌지 않고 사용자가 화면 버튼을 눌러야 반영된다. 같은 재료가 여럿이면 유통기한이 가장 가까운 것")
	public String suggestConsume(@ToolParam(description = "재료 이름") String itemName,
			@ToolParam(description = "먹은 양 (재고 단위 기준). 모르거나 다 먹었으면 비움",
					required = false) BigDecimal quantity,
			ToolContext toolContext) {
		ChatContext context = ChatContext.from(toolContext);
		context.countToolCall();
		if (itemName == null || itemName.isBlank()) {
			throw new IllegalArgumentException("재료 이름이 필요해요");
		}
		ChatQueries.Item item = matching(context.householdId(), itemName).stream()
			.min(Comparator.comparing(ChatQueries.Item::expiresOn, Comparator.nullsLast(Comparator.naturalOrder())))
			.orElse(null);
		if (item == null) {
			return "재고에 '" + itemName + "'이(가) 없어요. 제안을 만들지 않았어요.";
		}
		BigDecimal amount = quantity == null || quantity.signum() <= 0 || quantity.compareTo(item.quantity()) > 0
				? item.quantity() : quantity;
		context.suggest(ChatViews.Action.consume(item.id(), item.version(), item.name(), amount, item.unit()));
		return "제안을 만들었어요: " + item.name() + " " + amount(amount, item.unit()) + " 먹은 걸로 하기 (남은 양 "
				+ amount(item.quantity(), item.unit()) + "). 사용자가 아래 버튼을 눌러야 재고에 반영돼요.";
	}

	private List<ChatQueries.Item> matching(Long householdId, String name) {
		List<ChatQueries.Item> items = queries.items(householdId);
		String query = RecipeNames.canonical(name);
		if (query.isEmpty()) {
			return items;
		}
		return items.stream().filter(i -> {
			String itemName = RecipeNames.canonical(i.name());
			return itemName.contains(query) || (itemName.length() >= 2 && query.contains(itemName));
		}).toList();
	}

	private static ItemInfo info(ChatQueries.Item item, LocalDate today) {
		Long daysLeft = item.expiresOn() == null ? null : ChronoUnit.DAYS.between(today, item.expiresOn());
		return new ItemInfo(item.name(), amount(item.quantity(), item.unit()), location(item.location()),
				item.expiresOn(), daysLeft);
	}

	private static LocalDate date(String value, String name) {
		try {
			return LocalDate.parse(value == null ? "" : value.trim());
		}
		catch (DateTimeParseException ex) {
			throw new IllegalArgumentException(name + "은 YYYY-MM-DD 형식이어야 해요");
		}
	}

	private static ItemCategory category(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return ItemCategory.valueOf(value.trim().toUpperCase());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("모르는 분류예요: " + value);
		}
	}

	static String amount(BigDecimal quantity, QuantityUnit unit) {
		String number = quantity.stripTrailingZeros().toPlainString();
		return number + switch (unit) {
			case PIECE -> "개";
			case G -> "g";
			case KG -> "kg";
			case ML -> "ml";
			case L -> "L";
			case BAG -> "봉";
			case PACK -> "팩";
			case BUNCH -> "묶음";
		};
	}

	private static String location(StorageLocation location) {
		return switch (location) {
			case FRIDGE -> "냉장";
			case FREEZER -> "냉동";
			case PANTRY -> "실온";
		};
	}

	static String label(ItemCategory category) {
		return switch (category) {
			case VEGETABLE -> "채소";
			case FRUIT -> "과일";
			case MEAT -> "고기";
			case SEAFOOD -> "해산물";
			case EGG -> "달걀";
			case DAIRY -> "유제품";
			case TOFU_BEAN -> "두부·콩";
			case PROCESSED -> "가공식품";
			case SIDE_DISH -> "반찬";
			case SAUCE -> "양념";
			case GRAIN -> "곡류";
			case BEVERAGE -> "음료";
			case FROZEN_FOOD -> "냉동식품";
			case ETC -> "기타";
		};
	}

	/** @param daysLeft 유통기한까지 남은 날. 0이면 오늘까지, 음수면 지남 */
	record ItemInfo(String name, String quantity, String location, LocalDate expiresOn, Long daysLeft) {
	}

	record Inventory(LocalDate today, int count, List<ItemInfo> items) {
	}

	record Expiring(LocalDate today, int withinDays, List<ItemInfo> items) {
	}

	record CategoryAmount(String category, BigDecimal amount) {
	}

	/** 금액은 원 */
	record SpendingSummary(LocalDate from, LocalDate to, String category, int receiptCount, BigDecimal total,
			List<CategoryAmount> categories) {
	}

}
