package com.fridgebot.recommend;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.fridgebot.ai.AiCallException;
import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.ai.AiProperties;
import com.fridgebot.common.ApiException;
import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.InventoryItem;
import com.fridgebot.inventory.InventoryItemRepository;
import com.fridgebot.inventory.ItemStatus;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeEmbeddingStore;
import com.fridgebot.recipe.RecipeNames;
import com.fridgebot.recipe.RecipeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 냉장고 재료로 만들 수 있는 레시피 3개 (설계 2.6, ADR 0027).
 * 후보 찾기: 벡터 검색(임베딩을 켰을 때) + 가진 재료 이름이 들어간 레시피 → 냉장고와 맞춰 점수로 줄 세우기 →
 * AI가 상위 후보 안에서 3개를 골라 이유를 쓴다. AI가 실패하면 점수 순 3개에 규칙으로 만든 이유를 붙인다
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationService {

	/** 이 날 안에 유통기한이 끝나면 "임박" (오늘 포함 3일: D-2까지). 이미 지난 재료는 임박으로 보지 않는다 */
	static final int EXPIRING_DAYS = 3;

	static final int VECTOR_CANDIDATES = 40;

	static final int NAME_CANDIDATES = 40;

	/** AI에게 보여 줄 후보 수 */
	static final int AI_CANDIDATES = 8;

	static final String CACHE_PREFIX = "rec:";

	static final Duration CACHE_TTL = Duration.ofHours(6);

	/** 오늘 받은 추천. 가구 단위로 그날(한국 시간)만 홈에 보여 준다. 키에 날짜가 있어 다음 날이면 안 읽는다 */
	static final String TODAY_PREFIX = "rec:today:";

	private final HouseholdService householdService;

	private final InventoryItemRepository items;

	private final RecipeRepository recipes;

	private final RecipeEmbeddingStore embeddings;

	private final AiGateway gateway;

	private final AiProperties properties;

	private final RecommendAi ai;

	private final StringRedisTemplate redis;

	private final JsonMapper jsonMapper;

	private final TransactionTemplate transaction;

	private final Clock clock;

	public RecommendationViews.Result recommend(Long userId) {
		Long householdId = householdService.requireHouseholdId(userId);
		LocalDate today = TimeConfig.today(clock);
		List<InventoryItem> fridge = items.search(householdId, ItemStatus.ACTIVE, null, null);
		if (fridge.isEmpty()) {
			return new RecommendationViews.Result(List.of(), List.of(), "EMPTY_FRIDGE");
		}
		List<String> expiring = fridge.stream()
			.filter(i -> !i.getExpiresOn().isBefore(today) && !i.getExpiresOn().isAfter(today.plusDays(EXPIRING_DAYS - 1L)))
			.sorted(Comparator.comparing(InventoryItem::getExpiresOn))
			.map(InventoryItem::getName)
			.distinct()
			.toList();
		// 재고가 바뀌면(이름·유통기한) 키가 달라져 새로 계산한다
		String cacheKey = CACHE_PREFIX + householdId + ":" + sha256(today + "|" + fridge.stream()
			.map(i -> i.getName() + "@" + i.getExpiresOn())
			.sorted()
			.collect(Collectors.joining(",")));
		Optional<RecommendationViews.Result> cached = readCache(cacheKey);
		if (cached.isPresent()) {
			rememberToday(householdId, today, cached.get());
			return cached.get();
		}

		List<String> names = fridge.stream().map(InventoryItem::getName).distinct().toList();
		Map<Long, Double> similarity = vectorSearch(householdId, userId, names, expiring);
		List<Candidate> ranked = transaction.execute(status -> rank(householdId, names, expiring, similarity));
		if (ranked.isEmpty()) {
			return new RecommendationViews.Result(List.of(), expiring, "RULE");
		}
		List<Candidate> top = ranked.stream().limit(AI_CANDIDATES).toList();
		Map<Long, String> picks = aiPicks(householdId, userId, expiring, top);
		RecommendationViews.Result result = picks.isEmpty() ? new RecommendationViews.Result(
				top.stream().limit(RecommendAi.PICKS).map(c -> item(c, c.ruleReason())).toList(), expiring, "RULE")
				: new RecommendationViews.Result(fill(picks, top), expiring, "AI");
		writeCache(cacheKey, result);
		rememberToday(householdId, today, result);
		log.info("메뉴 추천: 후보 {}개(벡터 {}개) → {} {}개", ranked.size(), similarity.size(), result.source(),
				result.items().size());
		return result;
	}

	/** 임베딩을 켰으면 냉장고 재료로 글을 만들어 비슷한 레시피를 찾는다. 실패하면 빈 결과 (이름 검색만 쓴다) */
	private Map<Long, Double> vectorSearch(Long householdId, Long userId, List<String> names, List<String> expiring) {
		if (!gateway.embeddingEnabled()) {
			return Map.of();
		}
		String query = "재료: " + String.join(", ", names)
				+ (expiring.isEmpty() ? "" : ". 먼저 쓸 재료: " + String.join(", ", expiring));
		try {
			float[] vector = gateway.embed(AiFeature.EMBED, householdId, userId, List.of(query)).getFirst();
			Map<Long, Double> found = new LinkedHashMap<>();
			embeddings.search(householdId, properties.embeddingModel(), vector, VECTOR_CANDIDATES)
				.forEach(s -> found.put(s.recipeId(), s.similarity()));
			return found;
		}
		catch (AiCallException ex) {
			log.warn("메뉴 추천 임베딩 실패 code={} → 재료 이름으로만 찾음", ex.getCode());
			return Map.of();
		}
	}

	/** 두 길로 찾은 후보를 냉장고와 맞춰 보고, 가진 재료가 하나도 없는 레시피는 뺀 뒤 점수 순으로 */
	private List<Candidate> rank(Long householdId, List<String> names, List<String> expiring,
			Map<Long, Double> similarity) {
		Set<String> owned = RecipeNames.owned(names);
		Set<String> soon = RecipeNames.owned(expiring);
		Set<Long> ids = new LinkedHashSet<>(similarity.keySet());
		ids.addAll(recipes.findUsingIngredients(householdId, RecipeNames.withSynonyms(owned), NAME_CANDIDATES));
		if (ids.isEmpty()) {
			return List.of();
		}
		Map<Long, List<String>> ingredients = new LinkedHashMap<>();
		recipes.ingredientNames(ids)
			.forEach(i -> ingredients.computeIfAbsent(i.getRecipeId(), k -> new ArrayList<>()).add(i.getNormalizedName()));
		List<Candidate> candidates = new ArrayList<>();
		for (Recipe recipe : recipes.findAllById(ids)) {
			if (recipe.isHidden()) {
				continue;
			}
			List<String> all = ingredients.getOrDefault(recipe.getId(), List.of()).stream().distinct().toList();
			List<String> have = new ArrayList<>();
			List<String> lacking = new ArrayList<>();
			int always = 0;
			for (String name : all) {
				if (RecipeNames.isAlwaysAvailable(name)) {
					always++;
				}
				else if (RecipeNames.isOwned(name, owned)) {
					have.add(name);
				}
				else {
					lacking.add(name);
				}
			}
			if (have.isEmpty()) {
				continue;
			}
			List<String> usesSoon = have.stream().filter(n -> RecipeNames.isOwned(n, soon)).toList();
			candidates.add(new Candidate(recipe.getId(), recipe.getTitle(), have.size() + lacking.size() + always,
					have, usesSoon, lacking, similarity.getOrDefault(recipe.getId(), 0.0)));
		}
		candidates.sort(Comparator.comparingDouble(Candidate::score).reversed().thenComparing(Candidate::recipeId));
		return candidates;
	}

	/** AI는 하루 횟수 안에서만 부른다. 횟수를 다 썼으면 AI 없이 점수 순으로 답한다 */
	private Map<Long, String> aiPicks(Long householdId, Long userId, List<String> expiring, List<Candidate> top) {
		try {
			gateway.acquireDailyQuota(AiFeature.RECOMMEND, userId);
		}
		catch (ApiException ex) {
			log.info("메뉴 추천: 오늘 AI 횟수를 다 써 점수 순으로 답함");
			return Map.of();
		}
		return ai.pick(householdId, userId, expiring, top);
	}

	/** AI가 고른 것을 먼저, 3개가 안 되면 점수 순으로 채운다 */
	private static List<RecommendationViews.Item> fill(Map<Long, String> picks, List<Candidate> top) {
		Map<Long, Candidate> byId = top.stream()
			.collect(Collectors.toMap(Candidate::recipeId, c -> c, (a, b) -> a, LinkedHashMap::new));
		List<RecommendationViews.Item> result = new ArrayList<>();
		picks.forEach((id, reason) -> result.add(item(byId.get(id), reason)));
		for (Candidate c : top) {
			if (result.size() == RecommendAi.PICKS) {
				break;
			}
			if (!picks.containsKey(c.recipeId())) {
				result.add(item(c, c.ruleReason()));
			}
		}
		return result;
	}

	private static RecommendationViews.Item item(Candidate c, String reason) {
		return new RecommendationViews.Item(c.recipeId(), c.title(), reason, c.ingredientCount(), c.ownedCount(),
				c.expiring());
	}

	/** 오늘 이 가구가 마지막으로 받은 추천 (홈에 보여 줄 것). 없으면 빈 목록. AI를 부르지 않는다 */
	public RecommendationViews.Today today(Long userId) {
		Long householdId = householdService.requireHouseholdId(userId);
		return new RecommendationViews.Today(readCache(todayKey(householdId, TimeConfig.today(clock)))
			.map(RecommendationViews.Result::items)
			.orElse(List.of()));
	}

	private void rememberToday(Long householdId, LocalDate today, RecommendationViews.Result result) {
		if (!result.items().isEmpty()) {
			redis.opsForValue()
				.set(todayKey(householdId, today), jsonMapper.writeValueAsString(result), Duration.ofDays(1).plusHours(1));
		}
	}

	private static String todayKey(Long householdId, LocalDate today) {
		return TODAY_PREFIX + householdId + ":" + today;
	}

	private Optional<RecommendationViews.Result> readCache(String key) {
		String json = redis.opsForValue().get(key);
		if (json == null) {
			return Optional.empty();
		}
		try {
			return Optional.of(jsonMapper.readValue(json, RecommendationViews.Result.class));
		}
		catch (JacksonException ex) {
			return Optional.empty();
		}
	}

	private void writeCache(String key, RecommendationViews.Result result) {
		redis.opsForValue().set(key, jsonMapper.writeValueAsString(result), CACHE_TTL);
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
