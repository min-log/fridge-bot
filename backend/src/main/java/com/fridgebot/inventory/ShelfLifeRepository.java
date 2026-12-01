package com.fridgebot.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ShelfLifeRepository extends JpaRepository<ShelfLife, ShelfLife.Key> {

}
