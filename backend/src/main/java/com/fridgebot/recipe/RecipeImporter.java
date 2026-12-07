package com.fridgebot.recipe;

import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 공공 레시피 DB를 우리 레시피로 적재한다. 원본 번호(RCP_SEQ)로 찾아 있으면 고치고 없으면 넣으므로
 * 여러 번 돌려도 결과가 같다. 한 쪽(100건)씩 트랜잭션을 나눠 중간에 실패해도 앞쪽은 남는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecipeImporter {

	static final int PAGE_SIZE = 100;

	/** 원본 제목 길이 상한 (recipes.title) */
	static final int MAX_TITLE = 100;

	/** 결과에 남길 나누지 못한 재료 줄 예시 수 */
	static final int UNPARSED_SAMPLES = 20;

	private final RecipeRepository recipes;

	private final TransactionTemplate transaction;

	/**
	 * @param created 새로 넣은 레시피 수
	 * @param updated 원본이 바뀌어 고친 수
	 * @param skipped 제목·재료가 없어 넣지 않은 수
	 * @param lines 재료 줄 수
	 * @param named 이름을 나눈 줄 수 (재고와 비교할 수 있음)
	 * @param quantified 양·단위까지 재고 단위로 나눈 줄 수
	 * @param unparsed 이름을 나누지 못한 줄 예시
	 */
	public record Report(int created, int updated, int unchanged, int skipped, int lines, int named, int quantified,
			List<String> unparsed) {

		public double namedRate() {
			return lines == 0 ? 0 : (double) named / lines;
		}

		public double quantifiedRate() {
			return lines == 0 ? 0 : (double) quantified / lines;
		}

	}

	/** limit가 0보다 크면 그만큼만 적재한다 (처음 시험할 때) */
	public Report importAll(PublicRecipeClient client, int limit) {
		Counter counter = new Counter();
		int start = 1;
		int total = Integer.MAX_VALUE;
		while (start <= total && (limit <= 0 || start <= limit)) {
			int end = start + PAGE_SIZE - 1;
			if (limit > 0) {
				end = Math.min(end, limit);
			}
			PublicRecipeClient.Page page = client.fetch(start, end);
			total = page.totalCount();
			if (page.rows().isEmpty()) {
				break;
			}
			transaction.executeWithoutResult(status -> page.rows().forEach(row -> save(row, counter)));
			log.info("레시피 적재 {}~{} / {}", start, end, total);
			start = end + 1;
		}
		return counter.report();
	}

	private void save(PublicRecipeClient.Row row, Counter counter) {
		String title = row.title().length() > MAX_TITLE ? row.title().substring(0, MAX_TITLE) : row.title();
		List<IngredientLine> lines = IngredientParser.parse(row.ingredients(), title);
		if (row.externalId().isEmpty() || title.isEmpty() || lines.isEmpty()) {
			counter.skipped++;
			return;
		}
		counter.count(lines);
		recipes.findBySourceAndExternalId(RecipeSource.PUBLIC_DB, row.externalId()).ifPresentOrElse(existing -> {
			if (existing.refresh(title, row.category(), row.steps(), lines)) {
				counter.updated++;
			}
			else {
				counter.unchanged++;
			}
		}, () -> {
			recipes.save(Recipe.fromPublicDb(row.externalId(), title, row.category(), row.steps(), lines));
			counter.created++;
		});
	}

	private static final class Counter {

		int created;

		int updated;

		int unchanged;

		int skipped;

		int lines;

		int named;

		int quantified;

		final List<String> unparsed = new ArrayList<>();

		void count(List<IngredientLine> parsed) {
			for (IngredientLine line : parsed) {
				lines++;
				if (line.hasName()) {
					named++;
				}
				else if (unparsed.size() < UNPARSED_SAMPLES) {
					unparsed.add(line.rawText());
				}
				if (line.hasQuantity()) {
					quantified++;
				}
			}
		}

		Report report() {
			return new Report(created, updated, unchanged, skipped, lines, named, quantified, List.copyOf(unparsed));
		}

	}

}
