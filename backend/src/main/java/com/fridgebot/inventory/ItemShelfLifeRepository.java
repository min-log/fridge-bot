package com.fridgebot.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemShelfLifeRepository extends JpaRepository<ItemShelfLife, ItemShelfLife.Key> {

}
