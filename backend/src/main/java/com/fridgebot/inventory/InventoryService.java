package com.fridgebot.inventory;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

	/** 등록 화면에서 유통기한을 미리 보여 준다. 비워서 등록하면 서버가 같은 규칙으로 정한다 (구매일 = 오늘) */
	@Transactional(readOnly = true)
	public ExpiryEstimate estimateExpiry(String name, ItemCategory category, StorageLocation location) {
		int days = shelfLifePolicy.days(name, category, location);
		return new ExpiryEstimate(today().plusDays(days), days);
	}

	public record ExpiryEstimate(LocalDate expiresOn, int days) {
	}

	/**
	 * 한 트랜잭션에서 담는다. 하나라도 실패하면 모두 되돌린다.
	 * 이미 있는 재고와 합쳐진 재료는 같은 재고가 여러 번 돌아올 수 있어 한 번만 돌려준다 (마지막 상태)
	 */
	@Transactional
	public List<InventoryItemView> createAll(Long userId, List<NewItem> requests) {
		return createAll(userId, requests, null);
	}

	/**
	 * 영수증 확정에서 담는다. 담기 기록(ADD)에 영수증을 남겨, 같은 재료와 합쳐져도 어느 영수증에서 왔는지 알 수 있다.
	 * 호출하는 쪽의 트랜잭션에 함께 묶인다
	 */
	@Transactional
	public List<InventoryItemView> createAll(Long userId, List<NewItem> requests, Long receiptId) {
		Map<Long, InventoryItemView> byId = new LinkedHashMap<>();
		requests.forEach(request -> {
			InventoryItemView view = create(userId, request, receiptId);
			byId.put(view.id(), view);
		});
		return List.copyOf(byId.values());
	}

	/** 영수증 확정으로 담긴 재고의 지금 상태. 확정을 다시 호출했을 때 같은 결과를 돌려주는 데 쓴다 */
	@Transactional(readOnly = true)
	public List<InventoryItemView> itemsFromReceipt(Long receiptId) {
		LocalDate today = today();
		return itemRepository.findAllById(eventRepository.findItemIdsByReceiptId(receiptId))
			.stream()
			.sorted(Comparator.comparing(InventoryItem::getId))
			.map(item -> InventoryItemView.of(item, today))
			.toList();
	}

	@Transactional
	public InventoryItemView create(Long userId, NewItem request) {
		return create(userId, request, null);
	}

	/**
	 * 장보기에서 산 재료를 담는다. 같은 재료가 있어도 합치지 않고 새 줄로 둔다:
	 * 체크를 취소하면 이 줄만 지워야 해서다 (ADR 0013). 호출하는 쪽의 트랜잭션에 묶인다
	 */
	@Transactional
	public InventoryItemView createSeparately(Long userId, NewItem request) {
		return create(userId, request, null, false);
	}

	/**
	 * 장보기 체크 취소: 그때 담은 재고를 지운다. 이미 조금이라도 쓰거나 버렸으면 지우지 않는다.
	 * 냉장고에서 먼저 지운 재고면 그대로 둔다
	 */
	@Transactional
	public void deleteBought(Long userId, Long itemId) {
		Long householdId = householdService.requireHouseholdId(userId);
		InventoryItem item = itemRepository.findByIdAndHouseholdIdAndStatusNot(itemId, householdId, ItemStatus.DELETED)
			.orElse(null);
		if (item == null) {
			return;
		}
		boolean used = item.getStatus() != ItemStatus.ACTIVE || eventRepository.findByItemIdOrderById(itemId)
			.stream()
			.anyMatch(e -> e.getType() == InventoryEventType.CONSUME || e.getType() == InventoryEventType.DISCARD);
		if (used) {
			throw ApiException.conflict("BOUGHT_ITEM_USED", "이미 쓰거나 버린 재료라 되돌릴 수 없어요.");
		}
		saveChange(item, item.delete(userId));
	}

	/** 이 이름으로 마지막에 담은 재고 (장보기에서 산 재료의 분류·보관 위치를 이전처럼 맞추는 데 쓴다) */
	@Transactional(readOnly = true)
	public Optional<InventoryItem> lastWithName(Long householdId, String name) {
		return itemRepository.findFirstByHouseholdIdAndNameOrderByIdDesc(householdId, name.strip());
	}

	private InventoryItemView create(Long userId, NewItem request, Long receiptId) {
		return create(userId, request, receiptId, true);
	}

	private InventoryItemView create(Long userId, NewItem request, Long receiptId, boolean mergeSame) {
		Long householdId = householdService.requireHouseholdId(userId);
		LocalDate today = today();
		LocalDate purchasedOn = request.purchasedOn() == null ? today : request.purchasedOn();
		if (purchasedOn.isAfter(today)) {
			throw ApiException.badRequest("INVALID_PURCHASE_DATE", "구매일은 오늘 이후일 수 없습니다.");
		}
		LocalDate estimated = request.expiresOn() == null
				? shelfLifePolicy.estimate(request.name(), request.category(), request.location(), purchasedOn) : null;
		String name = request.name().strip();
		LocalDate expiresOn = request.expiresOn() != null ? request.expiresOn() : estimated;
		InventoryItem same = !mergeSame ? null : itemRepository
			.findFirstByHouseholdIdAndStatusAndNameAndCategoryAndUnitAndLocationAndExpiresOnOrderById(householdId,
					ItemStatus.ACTIVE, name, request.category(), request.unit(), request.location(), expiresOn)
			.orElse(null);
		if (same != null) {
			return saveChange(same,
					same.addMore(userId, request.quantity(), request.expiresOn() != null).fromReceipt(receiptId));
		}
		InventoryItem item = itemRepository.save(new InventoryItem(householdId, name,
				request.category(), request.quantity(), request.unit(), request.location(), purchasedOn,
				request.expiresOn(), estimated));
		eventRepository.save(item.added(userId).fromReceipt(receiptId));
		return InventoryItemView.of(item, today);
	}

	@Transactional
	public InventoryItemView update(Long userId, Long itemId, Long version, Changes changes) {
		InventoryItem item = findForChange(userId, itemId, version);
		LocalDate reestimate = null;
		if (item.needsReestimate(changes)) {
			reestimate = shelfLifePolicy.estimate(changes.name() != null ? changes.name() : item.getName(),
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
