package com.fridgebot.inventory;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryEventRepository extends JpaRepository<InventoryEvent, Long> {

	List<InventoryEvent> findByItemIdOrderById(Long itemId);

}
