package com.fridgebot.inventory;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface InventoryItemRepository
		extends JpaRepository<InventoryItem, Long>, JpaSpecificationExecutor<InventoryItem> {

	Sort BY_EXPIRY = Sort.by("expiresOn", "id");

	/** 삭제한 재고는 없는 것으로 본다. 다른 가구의 재고도 찾지 못한다 (ADR 0006). */
	default Optional<InventoryItem> findVisible(Long id, Long householdId) {
		return findByIdAndHouseholdIdAndStatusNot(id, householdId, ItemStatus.DELETED);
	}

	Optional<InventoryItem> findByIdAndHouseholdIdAndStatusNot(Long id, Long householdId, ItemStatus status);

	/** 이름·분류·단위·보관 위치·유통기한이 모두 같은 남은 재고. 또 담을 때 양을 합친다 */
	Optional<InventoryItem> findFirstByHouseholdIdAndStatusAndNameAndCategoryAndUnitAndLocationAndExpiresOnOrderById(
			Long householdId, ItemStatus status, String name, ItemCategory category, QuantityUnit unit,
			StorageLocation location, LocalDate expiresOn);

	Optional<InventoryItem> findFirstByHouseholdIdAndNameOrderByIdDesc(Long householdId, String name);

	default List<InventoryItem> search(Long householdId, ItemStatus status, StorageLocation location,
			LocalDate expiresOnOrBefore) {
		Specification<InventoryItem> spec = (root, query, cb) -> cb.and(
				cb.equal(root.get("householdId"), householdId), cb.equal(root.get("status"), status));
		if (location != null) {
			spec = spec.and((root, query, cb) -> cb.equal(root.get("location"), location));
		}
		if (expiresOnOrBefore != null) {
			spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("expiresOn"), expiresOnOrBefore));
		}
		return findAll(spec, BY_EXPIRY);
	}

}
