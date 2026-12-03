package com.fridgebot.inventory;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 재료 이름별 기본 보관 일수. 카테고리 기본값({@link ShelfLife})보다 먼저 쓴다 */
@Entity
@Table(name = "item_shelf_life")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ItemShelfLife {

	@EmbeddedId
	private Key id;

	@Column(nullable = false)
	private int defaultDays;

	/** @param name 띄어쓰기를 뺀 재료 이름 */
	@Embeddable
	public record Key(@Column(name = "name") String name,
			@Enumerated(EnumType.STRING) @Column(name = "location") StorageLocation location) implements Serializable {
	}

}
