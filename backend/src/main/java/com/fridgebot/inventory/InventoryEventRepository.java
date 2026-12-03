package com.fridgebot.inventory;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface InventoryEventRepository extends JpaRepository<InventoryEvent, Long> {

	List<InventoryEvent> findByItemIdOrderById(Long itemId);

	@Query("select distinct e.itemId from InventoryEvent e where e.receiptId = :receiptId order by e.itemId")
	List<Long> findItemIdsByReceiptId(Long receiptId);

}
