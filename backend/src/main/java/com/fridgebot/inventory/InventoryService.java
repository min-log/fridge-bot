package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fridgebot.common.ApiException;
import com.fridgebot.common.TimeConfig;
import com.fridgebot.household.HouseholdService;
import com.fridgebot.inventory.InventoryItem.Changes;
import com.fridgebot.inventory.InventoryItem.VersionConflictException;
import com.fridgebot.user.User;
import com.fridgebot.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {

	private final InventoryItemRepository itemRepository;

	private final InventoryEventRepository eventRepository;

	private final HouseholdService householdService;

	private final ShelfLifePolicy shelfLifePolicy;

	private final UserRepository userRepository;

	private final Clock clock;

	@Transactional(readOnly = true)
	public List<InventoryItemView> list(Long userId, ItemStatus status, StorageLocation location,
			Integer expiringWithinDays) {
		Long householdId = householdService.requireHouseholdId(userId);
		LocalDate today = today();
		LocalDate until = expiringWithinDays == null ? null : today.plusDays(expiringWithinDays);
		return itemRepository.search(householdId, status == null ? ItemStatus.ACTIVE : status, location, until)
			.stream()
			.map(item -> InventoryItemView.of(item, today))
			.toList();
	}

	@Transactional(readOnly = true)
	public InventoryItemView get(Long userId, Long itemId) {
		return InventoryItemView.of(find(userId, itemId), today());
	}

	@Transactional
	public InventoryItemView create(Long userId, NewItem request) {
		Long householdId = householdService.requireHouseholdId(userId);
		LocalDate today = today();
		LocalDate purchasedOn = request.purchasedOn() == null ? today : request.purchasedOn();
		if (purchasedOn.isAfter(today)) {
			throw ApiException.badRequest("INVALID_PURCHASE_DATE", "구매일은 오늘 이후일 수 없습니다.");
		}
		LocalDate estimated = request.expiresOn() == null
				? shelfLifePolicy.estimate(request.category(), request.location(), purchasedOn) : null;
		InventoryItem item = itemRepository.save(new InventoryItem(householdId, request.name().strip(),
				request.category(), request.quantity(), request.unit(), request.location(), purchasedOn,
				request.expiresOn(), estimated));
		eventRepository.save(item.added(userId));
		return InventoryItemView.of(item, today);
	}

	@Transactional
	public InventoryItemView update(Long userId, Long itemId, Long version, Changes changes) {
		InventoryItem item = findForChange(userId, itemId, version);
		LocalDate reestimate = null;
		if (item.needsReestimate(changes)) {
			reestimate = shelfLifePolicy.estimate(
					changes.category() != null ? changes.category() : item.getCategory(),
					changes.location() != null ? changes.location() : item.getLocation(), item.getPurchasedOn());
		}
		Changes normalized = changes.name() == null ? changes
				: new Changes(changes.name().strip(), changes.category(), changes.quantity(), changes.unit(),
						changes.location(), changes.expiresOn());
		InventoryEvent event = item.update(userId, normalized, reestimate);
		return saveChange(item, event);
	}

	@Transactional
	public InventoryItemView consume(Long userId, Long itemId, Long version, BigDecimal amount) {
		InventoryItem item = findForChange(userId, itemId, version);
		return saveChange(item, item.consume(userId, amount));
	}

	@Transactional
	public InventoryItemView discard(Long userId, Long itemId, Long version, DiscardReason reason) {
		InventoryItem item = findForChange(userId, itemId, version);
		return saveChange(item, item.discard(userId, reason));
	}

	@Transactional
	public void delete(Long userId, Long itemId, Long version) {
		InventoryItem item = findForChange(userId, itemId, version);
		saveChange(item, item.delete(userId));
	}

	@Transactional(readOnly = true)
	public List<InventoryEventView> events(Long userId, Long itemId) {
		InventoryItem item = find(userId, itemId);
		List<InventoryEvent> events = eventRepository.findByItemIdOrderById(item.getId());
		Map<Long, String> nicknames = userRepository
			.findAllById(events.stream().map(InventoryEvent::getUserId).distinct().toList())
			.stream()
			.collect(Collectors.toMap(User::getId, User::getNickname));
		return events.stream()
			.map(e -> new InventoryEventView(e.getId(), e.getUserId(), nicknames.get(e.getUserId()), e.getType(),
					e.getQuantityDelta(), e.getReason(), e.getCreatedAt()))
			.toList();
	}

	private InventoryItem find(Long userId, Long itemId) {
		Long householdId = householdService.requireHouseholdId(userId);
		return itemRepository.findVisible(itemId, householdId)
			.orElseThrow(() -> ApiException.notFound("ITEM_NOT_FOUND", "재고를 찾을 수 없습니다."));
	}

	/** 요청의 version이 현재와 다르면 409와 함께 최신 상태를 돌려줘 화면이 다시 그릴 수 있게 한다. */
	private InventoryItem findForChange(Long userId, Long itemId, Long version) {
		InventoryItem item = find(userId, itemId);
		try {
			item.requireVersion(version);
		}
		catch (VersionConflictException ex) {
			throw ApiException.conflict("VERSION_CONFLICT", "다른 곳에서 먼저 바뀌었습니다. 최신 내용을 확인해 주세요.")
				.with("current", InventoryItemView.of(item, today()));
		}
		return item;
	}

	/**
	 * 같은 version으로 동시에 들어온 요청은 둘 다 위 검사를 통과할 수 있다.
	 * flush 시 UPDATE ... WHERE version = ? 가 0건이면 낙관적 락 예외가 나고 409로 바뀐다 (ApiExceptionHandler).
	 */
	private InventoryItemView saveChange(InventoryItem item, InventoryEvent event) {
		itemRepository.flush();
		if (event != null) {
			eventRepository.save(event);
		}
		return InventoryItemView.of(item, today());
	}

	private LocalDate today() {
		return TimeConfig.today(clock);
	}

	public record NewItem(String name, ItemCategory category, BigDecimal quantity, QuantityUnit unit,
			StorageLocation location, LocalDate purchasedOn, LocalDate expiresOn) {
	}

}
