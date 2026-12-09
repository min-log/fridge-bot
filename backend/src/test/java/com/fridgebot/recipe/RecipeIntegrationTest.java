package com.fridgebot.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.fridgebot.household.HouseholdService;
import com.fridgebot.support.IntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공공 레시피 API 대신 로컬 HTTP 서버가 COOKRCP01 형식으로 답한다.
 * 레시피 내용은 테스트용으로 쓴 예시다 (원본 데이터가 아님).
 */
class RecipeIntegrationTest extends IntegrationTestSupport {

	@Autowired
	RecipeImporter importer;

	@Autowired
	HouseholdService householdService;

	@Autowired
	JsonMapper jsonMapper;

	@Autowired
	JdbcClient jdbc;

	HttpServer server;

	/** 서버가 돌려줄 원본 행 (RCP_SEQ 순서) */
	final List<Map<String, String>> rows = new CopyOnWriteArrayList<>();

	final List<String> requested = new CopyOnWriteArrayList<>();

	volatile String resultCode = "INFO-000";

	/** 테스트마다 다른 원본 번호·이름을 써 다른 테스트의 레시피와 섞이지 않게 한다 */
	String tag;

	Long owner;

	@BeforeEach
	void setUp() throws IOException {
		tag = UUID.randomUUID().toString().substring(0, 8);
		owner = newUser("나");
		householdService.create(owner, "우리 집");
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			requested.add(path);
			String[] parts = path.split("/");
			int start = Integer.parseInt(parts[parts.length - 2]);
			int end = Integer.parseInt(parts[parts.length - 1]);
			byte[] body = response(start, end).getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	@Test
	void importsAllPagesIdempotentlyAndCountsParsedLines() {
		rows.add(row(tag + "-1", "새우두부계란찜", "반찬", """
				새우두부계란찜
				연두부 75g(3/4모), 칵테일새우 20g(5마리), 달걀 30g(1/2개)
				●양념 : 소금 약간, 200g""", "1. 연두부는 체에 받쳐 물기를 뺀다.a", "2. 새우와 달걀을 넣고 찐다.b"));
		for (int i = 2; i <= 105; i++) {
			rows.add(row(tag + "-" + i, "시험요리" + tag + i, "밥", "쌀 100g, 물 200ml", "1. 끓인다."));
		}

		RecipeImporter.Report first = importer.importAll(client(), 0);

		assertThat(first.created()).isEqualTo(105);
		assertThat(requested).extracting(p -> p.substring(p.indexOf("/COOKRCP01/")))
			.containsExactly("/COOKRCP01/json/1/100", "/COOKRCP01/json/101/200");
		assertThat(requested.getFirst()).contains("/test-key/");
		// 첫 레시피: 5줄 중 이름 4줄(200g만 실패), 양·단위 3줄(75g, 30g의 1/2개는 g로, 소금 약간 제외)
		assertThat(first.lines()).isEqualTo(5 + 104 * 2);
		assertThat(first.unparsed()).containsExactly("200g");

		// 다시 적재해도 그대로, 원본이 바뀐 것만 고친다
		rows.set(1, row(tag + "-2", "시험요리" + tag + "2", "밥", "쌀 150g, 물 200ml", "1. 끓인다."));
		RecipeImporter.Report second = importer.importAll(client(), 0);
		assertThat(second.created()).isZero();
		assertThat(second.updated()).isEqualTo(1);
		assertThat(second.unchanged()).isEqualTo(104);
		assertThat(jdbc.sql("select count(*) from recipes where external_id like :tag")
			.param("tag", tag + "-%")
			.query(Long.class)
			.single()).isEqualTo(105L);
	}

	@Test
	void limitImportsOnlyFirstRecipes() {
		for (int i = 1; i <= 5; i++) {
			rows.add(row(tag + "-" + i, "제한" + tag + i, "밥", "쌀 100g", "1. 끓인다."));
		}

		assertThat(importer.importAll(client(), 2).created()).isEqualTo(2);
		assertThat(requested).singleElement().satisfies(p -> assertThat(p).endsWith("/json/1/2"));
	}

	@Test
	void apiErrorStopsImport() {
		resultCode = "INFO-100";

		assertThatThrownBy(() -> importer.importAll(client(), 0)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("INFO-100");
	}

	@Test
	void searchAndDetailShowWhatIsInMyFridge() {
		rows.add(row(tag + "-1", "두부" + tag + "조림", "반찬", """
				두부 300g(1모), 다진 마늘 1작은술, 대파 10g
				양념장
				진간장 2큰술, 물 3큰술""", "1. 두부를 도톰하게 썬다.a", "2. 양념장을 끼얹어 조린다."));
		rows.add(row(tag + "-2", "두부" + tag, "반찬", "두부 100g", "1. 썬다."));
		importer.importAll(client(), 0);
		addItem("두부");
		addItem("마늘");
		addItem("간장");

		MvcTestResult found = get("/api/recipes?q=" + "두부" + tag);
		// 이름이 같은 것이 먼저
		assertThat(found).bodyJson().extractingPath("$.items[*].title").asArray()
			.containsExactly("두부" + tag, "두부" + tag + "조림");
		assertThat(found).bodyJson().extractingPath("$.items[1].ingredientCount").isEqualTo(5);
		// 두부·다진 마늘·진간장·물(늘 있음) / 대파 없음
		assertThat(found).bodyJson().extractingPath("$.items[1].ownedCount").isEqualTo(4);
		assertThat(found).bodyJson().extractingPath("$.hasNext").isEqualTo(false);

		String id = String.valueOf((Integer) JsonPath.read(body(found), "$.items[1].id"));
		MvcTestResult detail = get("/api/recipes/" + id);
		assertThat(detail).hasStatus(HttpStatus.OK);
		assertThat(detail).bodyJson().extractingPath("$.ingredients[*].name").asArray()
			.containsExactly("두부", "다진 마늘", "대파", "진간장", "물");
		assertThat(detail).bodyJson().extractingPath("$.ingredients[*].owned").asArray()
			.containsExactly(true, true, false, true, true);
		assertThat(detail).bodyJson().extractingPath("$.ingredients[3].section").isEqualTo("양념장");
		assertThat(detail).bodyJson().extractingPath("$.ingredients[0].amountText").isEqualTo("300g");
		assertThat(detail).bodyJson().extractingPath("$.steps").asArray()
			.containsExactly("두부를 도톰하게 썬다.", "양념장을 끼얹어 조린다.");
		assertThat(detail).bodyJson().extractingPath("$.attribution").isEqualTo("식품의약품안전처 조리식품의 레시피 DB");
	}

	@Test
	void hiddenAndOtherHouseholdRecipesAreNotVisible() {
		Long stranger = newUser("남");
		Long strangerHousehold = householdService.create(stranger, "남의 집").id();
		Long theirs = insertRecipe(strangerHousehold, "남의레시피" + tag, false);
		Long hidden = insertRecipe(null, "숨긴레시피" + tag, true);
		Long mine = insertRecipe(householdService.getMine(owner).id(), "우리레시피" + tag, false);

		assertThat(get("/api/recipes/" + theirs)).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("RECIPE_NOT_FOUND");
		assertThat(get("/api/recipes/" + hidden)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get("/api/recipes/" + mine)).hasStatus(HttpStatus.OK);
		assertThat(get("/api/recipes?q=" + tag)).bodyJson().extractingPath("$.items[*].title").asArray()
			.containsExactly("우리레시피" + tag);
		// %, _는 글자 그대로 찾는다
		assertThat(get("/api/recipes?q=%25")).hasStatus(HttpStatus.OK);
	}

	@Test
	void savedRecipesAreSharedInTheHouseholdNewestFirst() {
		Long first = insertRecipe(null, "첫찜" + tag, false);
		Long second = insertRecipe(null, "둘째찜" + tag, false);
		Long hiddenLater = insertRecipe(null, "나중에숨김" + tag, false);
		Long theirs = insertRecipe(householdService.create(newUser("남"), "남의 집").id(), "남의레시피" + tag, false);

		assertThat(get("/api/recipes/" + first)).bodyJson().extractingPath("$.saved").isEqualTo(false);
		assertThat(send("PUT", "/api/recipes/" + first + "/saved", owner)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("PUT", "/api/recipes/" + first + "/saved", owner)).as("두 번 눌러도 한 번").hasStatus(HttpStatus.NO_CONTENT);
		send("PUT", "/api/recipes/" + second + "/saved", owner);
		send("PUT", "/api/recipes/" + hiddenLater + "/saved", owner);
		assertThat(send("PUT", "/api/recipes/" + theirs + "/saved", owner)).hasStatus(HttpStatus.NOT_FOUND);

		jdbc.sql("update recipes set hidden = true where id = :id").param("id", hiddenLater).update();
		assertThat(get("/api/recipes/" + first)).bodyJson().extractingPath("$.saved").isEqualTo(true);
		assertThat(get("/api/recipes/saved")).bodyJson().extractingPath("$.items[*].title").asArray()
			.containsExactly("둘째찜" + tag, "첫찜" + tag);

		// 같은 가구 사람도 같은 찜 목록을 본다
		String code = householdService.getMine(owner).inviteCode();
		Long family = newUser("가족");
		householdService.join(family, code);
		assertThat(send("GET", "/api/recipes/saved", family)).bodyJson().extractingPath("$.items[*].id").asArray()
			.containsExactly(second.intValue(), first.intValue());

		assertThat(send("DELETE", "/api/recipes/" + second + "/saved", family)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send("DELETE", "/api/recipes/" + second + "/saved", family)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get("/api/recipes/saved")).bodyJson().extractingPath("$.items[*].title").asArray()
			.containsExactly("첫찜" + tag);
	}

	private MvcTestResult send(String method, String uri, Long userId) {
		return mvc.method(org.springframework.http.HttpMethod.valueOf(method))
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, bearer(userId))
			.exchange();
	}

	private Long insertRecipe(Long householdId, String title, boolean hidden) {
		return jdbc.sql("""
				insert into recipes (household_id, title, normalized_title, steps, source, hidden)
				values (:h, :t, :t, '썬다.', 'USER', :hidden) returning id""")
			.param("h", householdId)
			.param("t", title)
			.param("hidden", hidden)
			.query(Long.class)
			.single();
	}

	private void addItem(String name) {
		assertThat(mvc.post().uri("/api/items").header(HttpHeaders.AUTHORIZATION, bearer(owner))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name":"%s","category":"ETC","quantity":1,"unit":"PIECE","location":"FRIDGE"}""".formatted(name)))
			.hasStatus(HttpStatus.CREATED);
	}

	private MvcTestResult get(String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange();
	}

	private PublicRecipeClient client() {
		return new PublicRecipeClient(HttpClient.newHttpClient(), jsonMapper,
				"http://127.0.0.1:" + server.getAddress().getPort() + "/api/", "test-key");
	}

	private static Map<String, String> row(String seq, String name, String category, String parts, String... steps) {
		Map<String, String> row = new LinkedHashMap<>();
		row.put("RCP_SEQ", seq);
		row.put("RCP_NM", name);
		row.put("RCP_PAT2", category);
		row.put("RCP_PARTS_DTLS", parts);
		for (int i = 1; i <= 20; i++) {
			row.put("MANUAL%02d".formatted(i), i <= steps.length ? steps[i - 1] : "");
		}
		return row;
	}

	private String response(int start, int end) {
		if (!resultCode.equals("INFO-000")) {
			return jsonMapper.writeValueAsString(Map.of("RESULT", Map.of("CODE", resultCode, "MSG", "인증키가 유효하지 않습니다.")));
		}
		List<Map<String, String>> page = new ArrayList<>();
		for (int i = start; i <= Math.min(end, rows.size()); i++) {
			page.add(rows.get(i - 1));
		}
		Map<String, Object> service = new LinkedHashMap<>();
		service.put("total_count", String.valueOf(rows.size()));
		service.put("row", page);
		service.put("RESULT", Map.of("CODE", page.isEmpty() ? "INFO-200" : "INFO-000", "MSG", "정상처리되었습니다."));
		return jsonMapper.writeValueAsString(Map.of("COOKRCP01", service));
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}
