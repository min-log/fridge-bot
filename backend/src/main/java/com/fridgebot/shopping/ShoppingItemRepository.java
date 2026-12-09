package com.fridgebot.shopping;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ShoppingItemRepository extends JpaRepository<ShoppingItem, Long> {

	Optional<ShoppingItem> findByIdAndHouseholdId(Long id, Long householdId);

	/** 살 것: 담은 순서대로 */
	List<ShoppingItem> findByHouseholdIdAndStatusOrderByIdAsc(Long householdId, ShoppingStatus status);

	/** 산 것(냉장고에 넣기 전): 체크한 순서대로 */
	List<ShoppingItem> findByHouseholdIdAndStatusOrderByBoughtAtAscIdAsc(Long householdId, ShoppingStatus status);

	Optional<ShoppingItem> findFirstByHouseholdIdAndNormalizedNameAndStatus(Long householdId, String normalizedName,
			ShoppingStatus status);

	/** 살 것으로 담긴 재료 이름 (비교용) */
	@Query("select s.normalizedName from ShoppingItem s where s.householdId = :householdId and s.status = 'TODO'")
	List<String> todoNames(Long householdId);

}
