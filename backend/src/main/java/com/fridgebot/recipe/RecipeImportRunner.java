package com.fridgebot.recipe;

import java.net.http.HttpClient;
import java.time.Duration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공공 레시피 DB 적재 명령. 앱을 {@code --import-recipes}로 띄우면 적재하고 끝난다 (Flyway가 아닌 별도 명령, 설계 6.3).
 * 서버: {@code docker compose run --rm app --import-recipes} (deploy/README.md).
 * 로컬(Testcontainers)은 앱을 끄면 DB가 사라지므로 {@code --keep-running}을 함께 주면 적재한 뒤 앱을 계속 띄워 둔다.
 * 인증키는 이 명령에만 필요하므로 application.yml이 아니라 실행할 때 환경변수 FOODSAFETY_API_KEY로 받는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecipeImportRunner implements ApplicationRunner {

	static final String OPTION = "import-recipes";

	static final String KEEP_RUNNING = "keep-running";

	static final String DEFAULT_BASE_URL = "https://openapi.foodsafetykorea.go.kr/api";

	private final RecipeImporter importer;

	private final JsonMapper jsonMapper;

	private final Environment environment;

	private final ConfigurableApplicationContext context;

	@Override
	public void run(ApplicationArguments args) {
		if (!args.containsOption(OPTION)) {
			return;
		}
		int exitCode = 0;
		try {
			String apiKey = environment.getProperty("FOODSAFETY_API_KEY", "").strip();
			if (apiKey.isEmpty()) {
				throw new IllegalStateException("FOODSAFETY_API_KEY 환경변수가 필요합니다 (식품안전나라 인증키)");
			}
			String baseUrl = environment.getProperty("app.recipe.public-api-base-url", DEFAULT_BASE_URL);
			int limit = Integer.parseInt(args.containsOption("import-limit")
					? args.getOptionValues("import-limit").getFirst() : "0");
			HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
			RecipeImporter.Report report = importer.importAll(new PublicRecipeClient(http, jsonMapper, baseUrl, apiKey),
					limit);
			log.info("레시피 적재 끝: 새로 {} · 고침 {} · 그대로 {} · 건너뜀 {}", report.created(), report.updated(),
					report.unchanged(), report.skipped());
			log.info("재료 나누기: {}줄 중 이름 {} ({}), 양·단위 {} ({})", report.lines(), report.named(),
					percent(report.namedRate()), report.quantified(), percent(report.quantifiedRate()));
			report.unparsed().forEach(line -> log.info("나누지 못한 줄: {}", line));
		}
		catch (RuntimeException ex) {
			log.error("레시피 적재 실패: {}", ex.getMessage());
			exitCode = 1;
		}
		if (args.containsOption(KEEP_RUNNING)) {
			log.info("적재를 마치고 앱을 계속 띄워 둔다 (--keep-running)");
			return;
		}
		int code = exitCode;
		System.exit(SpringApplication.exit(context, () -> code));
	}

	private static String percent(double rate) {
		return "%.1f%%".formatted(rate * 100);
	}

}
