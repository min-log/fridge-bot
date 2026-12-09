package com.fridgebot.menu;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import com.fridgebot.ai.AiFeature;
import com.fridgebot.ai.AiGateway;
import com.fridgebot.common.ApiException;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.menu.NaverSearch.SearchResult;
import com.fridgebot.menu.NaverSearch.UnavailableException;
import com.fridgebot.recipe.Recipe;
import com.fridgebot.recipe.RecipeDraft;
import com.fridgebot.recipe.RecipeRepository;
import com.fridgebot.recipe.RecipeSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 질문으로 메뉴 찾기 (설계 2.8, ADR 0012).
 * 네이버 검색 → AI가 메뉴 이름만 뽑음 → 메뉴마다 우리 레시피 DB에서 찾음.
 * 고른 메뉴가 DB에 없으면 검색 요약을 참고해 AI가 레시피를 쓰고, 규칙을 통과하면 공용 레시피로 저장한다.
 * AI·네이버 호출은 트랜잭션 밖에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MenuService {

	static final String CACHE_PREFIX = "menu:q:";

	static final Duration CACHE_TTL = Duration.ofDays(1);

	static final int MENU_SEARCH_RESULTS = 15;

	static final int RECIPE_SEARCH_RESULTS = 10;

	static final int SHOWN_LINKS = 5;

	/** 이름이 같지도, 서로 품지도 않을 때 같은 메뉴로 볼 pg_trgm 유사도 */
	static final double TITLE_SIMILARITY = 0.5;

	private final NaverSearch naver;

	private final MenuAi menuAi;

	private final AiGateway aiGateway;

	private final RecipeRepository recipes;

	private final HouseholdService householdService;

	private final StringRedisTemplate redis;

	private final JsonMapper jsonMapper;

	private final TransactionTemplate transaction;

	private final NaverQuota naverQuota;

	/** 메뉴 찾기를 지금 쓸 수 있는지 (화면이 질문 받기 전에 막는 데 쓴다) */
	public MenuViews.Status status() {
		if (!naver.configured()) {
			return new MenuViews.Status(false, "NOT_CONFIGURED");
		}
		if (naverQuota.exhausted()) {
			return new MenuViews.Status(false, "DAILY_LIMIT");
		}
		return new MenuViews.Status(true, null);
	}

	public MenuViews.SearchResult search(Long userId, String question) {
		Long householdId = householdService.requireHouseholdId(userId);
		String q = question.strip().replaceAll("\\s+", " ");
		String cacheKey = CACHE_PREFIX + sha256(q.replace(" ", ""));
		Optional<Cached> cached = readCache(cacheKey);
		if (cached.isPresent()) {
			return view(householdId, q, cached.get());
		}
		// 같은 질문은 하루 동안 검색·AI 없이 답하므로 횟수를 세지 않는다
		requireNaverOpen();
		aiGateway.acquireDailyQuota(AiFeature.MENU, userId);
		List<SearchResult> results = searchNaver(q, MENU_SEARCH_RESULTS);
		List<String> menus = withDishesFromOurRecipes(householdId,
				menuAi.menus(householdId, userId, q, results, name -> findRecipe(householdId, name).isPresent()),
				results);
		Cached found = new Cached(menus, links(results));
		if (!menus.isEmpty()) {
			writeCache(cacheKey, found);
		}
		log.info("메뉴 찾기: 검색 {}건 → 메뉴 {}개", results.size(), menus.size());
		return view(householdId, q, found);
	}

	public MenuViews.Resolved resolve(Long userId, String menuName) {
		Long householdId = householdService.requireHouseholdId(userId);
		String name = menuName.strip().replaceAll("\\s+", " ");
		Optional<Long> inDb = findRecipe(householdId, name);
		if (inDb.isPresent()) {
			log.info("메뉴 레시피: DB에 있음");
			return new MenuViews.Resolved(name, inDb.get(), false, List.of());
		}
		requireNaverOpen();
		aiGateway.acquireDailyQuota(AiFeature.RECIPE_GEN, userId);
		List<SearchResult> results = searchNaver(name + " 레시피", RECIPE_SEARCH_RESULTS);
		List<MenuViews.Link> links = links(results);
		// "별로였어요"로 숨긴 메뉴는 다시 만들지 않는다
		if (recipes.findBySourceAndExternalId(RecipeSource.GENERATED, Recipe.generatedKey(name)).isPresent()) {
			return new MenuViews.Resolved(name, null, false, links);
		}
		Optional<RecipeDraft> draft = menuAi.recipe(householdId, userId, name, results);
		if (draft.isEmpty()) {
			log.info("메뉴 레시피: AI 실패 → 링크만");
			return new MenuViews.Resolved(name, null, false, links);
		}
		// 제목은 고른 메뉴 이름으로 둔다 (다음에 같은 메뉴를 고르면 DB에서 바로 찾게)
		RecipeDraft named = new RecipeDraft(name, draft.get().ingredients(), draft.get().steps()).tidy();
		List<String> problems = named.problems();
		if (!problems.isEmpty()) {
			log.info("메뉴 레시피: 규칙 검사 실패 {} → 링크만", problems);
			return new MenuViews.Resolved(name, null, false, links);
		}
		Long recipeId = save(named, links, userId);
		log.info("메뉴 레시피: AI가 정리해 저장");
		return new MenuViews.Resolved(name, recipeId, true, links);
	}

	/**
	 * AI가 메뉴를 3개보다 적게 골랐으면, 검색 결과에 이름이 그대로 나온 우리 레시피로 채운다 (AI 없이 찾는 길).
	 * 최대 5개
	 */
	private List<String> withDishesFromOurRecipes(Long householdId, List<String> menus, List<SearchResult> results) {
		if (menus.size() >= 3 || results.isEmpty()) {
			return menus;
		}
		String text = results.stream()
			.map(r -> r.title() + " " + r.description())
			.reduce("", (a, b) -> a + " " + b)
			.replaceAll("\\s+", "");
		java.util.LinkedHashMap<String, String> merged = new java.util.LinkedHashMap<>();
		menus.forEach(m -> merged.put(m.replace(" ", ""), m));
		for (String title : recipes.findTitlesIn(householdId, text, MenuAi.MAX_MENUS)) {
			if (merged.size() >= MenuAi.MAX_MENUS) {
				break;
			}
			merged.putIfAbsent(title.replace(" ", ""), title);
		}
		if (merged.size() > menus.size()) {
			log.info("메뉴 후보: 검색 결과에 있는 우리 레시피로 채움 {}", merged.values());
		}
		return List.copyOf(merged.values());
	}

	private Long save(RecipeDraft draft, List<MenuViews.Link> links, Long userId) {
		List<String> urls = links.stream().map(MenuViews.Link::url).toList();
		try {
			return transaction.execute(status -> recipes.saveAndFlush(Recipe.generated(draft, urls, userId)).getId());
		}
		catch (DataIntegrityViolationException ex) {
			// 다른 요청이 같은 메뉴를 먼저 저장했다
			return recipes.findBySourceAndExternalId(RecipeSource.GENERATED, Recipe.generatedKey(draft.title()))
				.map(Recipe::getId)
				.orElseThrow(() -> ex);
		}
	}

	private MenuViews.SearchResult view(Long householdId, String question, Cached cached) {
		List<MenuViews.Menu> menus = cached.menus()
			.stream()
			.map(name -> new MenuViews.Menu(name, findRecipe(householdId, name).orElse(null)))
			.toList();
		return new MenuViews.SearchResult(question, menus, cached.links());
	}

	private Optional<Long> findRecipe(Long householdId, String name) {
		return recipes.findClosestTitle(householdId, name.replace(" ", ""), TITLE_SIMILARITY);
	}

	/** 오늘 네이버 한도를 다 썼으면 AI 횟수를 쓰기 전에 막는다 */
	private void requireNaverOpen() {
		if (naverQuota.exhausted()) {
			throw dailyLimit();
		}
	}

	private static ApiException dailyLimit() {
		return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MENU_SEARCH_DAILY_LIMIT",
				"오늘 메뉴 찾기 횟수를 다 썼어요. 내일 다시 이용해 주세요.");
	}

	private List<SearchResult> searchNaver(String query, int display) {
		try {
			return naver.blog(query, display);
		}
		catch (UnavailableException ex) {
			log.warn("네이버 검색을 쓸 수 없음 code={}: {}", ex.getCode(), ex.getMessage());
			if ("NAVER_LIMIT".equals(ex.getCode())) {
				throw dailyLimit();
			}
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MENU_SEARCH_UNAVAILABLE",
					"지금은 메뉴를 찾을 수 없어요. 레시피 이름으로 찾아 주세요.");
		}
	}

	private static List<MenuViews.Link> links(List<SearchResult> results) {
		return results.stream().limit(SHOWN_LINKS).map(r -> new MenuViews.Link(r.title(), r.link())).toList();
	}

	private Optional<Cached> readCache(String key) {
		String json = redis.opsForValue().get(key);
		if (json == null) {
			return Optional.empty();
		}
		try {
			return Optional.of(jsonMapper.readValue(json, Cached.class));
		}
		catch (JacksonException ex) {
			return Optional.empty();
		}
	}

	private void writeCache(String key, Cached value) {
		redis.opsForValue().set(key, jsonMapper.writeValueAsString(value), CACHE_TTL);
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** 질문 캐시. 레시피 번호는 DB가 늘어나므로 저장하지 않고 읽을 때 찾는다 */
	record Cached(List<String> menus, List<MenuViews.Link> links) {
	}

}
