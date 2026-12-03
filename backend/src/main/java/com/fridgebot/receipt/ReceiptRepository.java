package com.fridgebot.receipt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ReceiptRepository extends JpaRepository<Receipt, Long> {

	Optional<Receipt> findByIdAndHouseholdId(Long id, Long householdId);

	/** 확정은 한 영수증에 한 번만: 동시에 눌러도 뒤의 요청은 앞의 확정이 끝난 뒤 확정된 상태를 본다 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Receipt r where r.id = :id and r.householdId = :householdId")
	Optional<Receipt> findForConfirm(Long id, Long householdId);

	Optional<Receipt> findByHouseholdIdAndImageSha256(Long householdId, String imageSha256);

	@Query("""
			select r from Receipt r
			where r.householdId = :householdId and r.createdAt >= :from and r.createdAt < :to
			order by r.createdAt desc, r.id desc""")
	List<Receipt> findCreatedBetween(Long householdId, Instant from, Instant to);

	List<Receipt> findByCreatedAtBeforeAndImagePathIsNotNull(Instant before);

}
