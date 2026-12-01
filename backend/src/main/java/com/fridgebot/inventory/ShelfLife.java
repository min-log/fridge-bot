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

@Entity
@Table(name = "category_shelf_life")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShelfLife {

	@EmbeddedId
	private Key id;

	@Column(nullable = false)
	private int defaultDays;

	@Embeddable
	public record Key(
			@Enumerated(EnumType.STRING) @Column(name = "category") ItemCategory category,
			@Enumerated(EnumType.STRING) @Column(name = "location") StorageLocation location) implements Serializable {
	}

}
