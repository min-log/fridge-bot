import type { InventoryItem, NewItem } from '../api/types'
import type { ItemDraft } from './ItemSheet'

/** 이미 담은 재고를 시트로 고칠 때의 처음 값. 추정 유통기한은 비워 둬서 "두부 추천"으로 보인다 */
export function draftOfItem(item: InventoryItem): ItemDraft {
  return {
    name: item.name,
    category: item.category,
    unit: item.unit,
    location: item.location,
    quantity: item.quantity,
    expiresOn: item.expiresOnEstimated ? undefined : item.expiresOn,
  }
}

/**
 * 시트에서 바꾼 값만 고른다. 유통기한을 고르지 않았으면 보내지 않아 서버가 추정한다 (보관 위치를 옮기면 다시 추정).
 * 직접 정한 날짜를 추정 날짜로 되돌렸으면 그 날짜를 보낸다 (추정으로 되돌리는 API는 없다)
 */
export function itemChanges(item: InventoryItem, draft: ItemDraft, estimate: string | undefined): Partial<NewItem> {
  const changes: Partial<NewItem> = {}
  for (const key of ['name', 'category', 'unit', 'location', 'quantity'] as const) {
    if (draft[key] !== item[key]) Object.assign(changes, { [key]: draft[key] })
  }
  if (draft.expiresOn && draft.expiresOn !== item.expiresOn) changes.expiresOn = draft.expiresOn
  if (!draft.expiresOn && !item.expiresOnEstimated && estimate && estimate !== item.expiresOn) changes.expiresOn = estimate
  return changes
}

/** 돌아온 재고마다 이번 요청에서 담은 양. 서버는 이름·분류·단위·보관 위치·유통기한이 같으면 한 재고로 합친다 */
export function addedQuantities(created: InventoryItem[], requests: NewItem[]): Record<number, number> {
  const same = (item: InventoryItem, r: NewItem) =>
    r.name.trim() === item.name && r.category === item.category && r.unit === item.unit && r.location === item.location && (!r.expiresOn || r.expiresOn === item.expiresOn)
  return Object.fromEntries(created.map((item) => [item.id, requests.filter((r) => same(item, r)).reduce((sum, r) => sum + r.quantity, 0)]))
}
