package com.fridgebot.receipt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReceiptRepository extends JpaRepository<Receipt, Long> {

	Optional<Receipt> findByIdAndHouseholdId(Long id, Long householdId);

	Optional<Receipt> findByHouseholdIdAndImageSha256(Long householdId, String imageSha256);

	@Query("""
			select r from Receipt r
			where r.householdId = :householdId and r.createdAt >= :from and r.createdAt < :to
			order by r.createdAt desc, r.id desc""")
	List<Receipt> findCreatedBetween(Long householdId, Instant from, Instant to);

	List<Receipt> findByCreatedAtBeforeAndImagePathIsNotNull(Instant before);

}
