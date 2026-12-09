package com.fridgebot.ingredient;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fridgebot.ingredient.IngredientCatalog.Ingredient;
import com.fridgebot.inventory.ItemCategory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/**
 * 빌드할 때 프론트에서 가져온 재료 목록(classpath:ingredients/*.json, build.gradle)을 읽는다.
 * 흔한 재료를 먼저 두어 같은 이름이면 흔한 재료의 분류를 쓴다
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class IngredientCatalogConfig {

	static final List<String> FILES = List.of("ingredients/commonItems.json", "ingredients/ingredients.json");

	/** 목록 파일 한 줄. n: 이름, c: 분류, a: 별칭 (단위·보관 위치 등 나머지는 프론트만 쓴다) */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Raw(String n, String c, String a) {
	}

	@Bean
	IngredientCatalog ingredientCatalog(JsonMapper jsonMapper) throws IOException {
		List<Ingredient> ingredients = new ArrayList<>();
		for (String file : FILES) {
			try (InputStream in = new ClassPathResource(file).getInputStream()) {
				for (Raw raw : jsonMapper.readValue(in, Raw[].class)) {
					category(raw.c()).ifPresent(c -> ingredients.add(new Ingredient(raw.n(), raw.a(), c)));
				}
			}
		}
		IngredientCatalog catalog = new IngredientCatalog(ingredients);
		log.info("재료 목록 {}개 이름", catalog.size());
		return catalog;
	}

	private static Optional<ItemCategory> category(String value) {
		return Arrays.stream(ItemCategory.values()).filter(c -> c.name().equals(value)).findFirst();
	}

}
