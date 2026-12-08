import type { ItemCategory, Receipt, StorageLocation } from '../api/types'
import { findItem, type ItemPreset } from './commonItems'
import type { ItemDraft } from './ItemSheet'

/** 영수증에서 재료 담기 화면으로 넘기는 값 (라우터 state) */
export interface ReceiptHandoff {
  receiptId: number
  /** 확정 요청에 그대로 보낸다. 그사이 다른 곳에서 영수증을 고쳤으면 409 */
  version: number
  storeName: string | null
  drafts: ItemDraft[]
}

/** 재료 목록에 없는 이름의 보관 위치. 대부분 냉장, 냉동식품은 냉동, 곡물은 실온 */
const defaultLocation = (category: ItemCategory): StorageLocation =>
  category === 'FROZEN_FOOD' ? 'FREEZER' : category === 'GRAIN' ? 'PANTRY' : 'FRIDGE'

/**
 * 읽은 품목 중 재고에 넣을 것을 담기 목록의 재료로 바꾼다. selected(품목 id)를 주면 그 품목만, 없으면 재고 제외가 아닌 품목을 쓴다.
 * 분류·양·단위는 영수증 값을 그대로 쓰고, 영수증에 없는 보관 위치는 이름이 같은 재료에서 가져온다.
 * 담기 목록은 이름으로 구분하므로 같은 이름은 한 재료로 둔다. 단위가 같으면 양을 더하고, 다르면 먼저 나온 것만 남긴다
 * (영수증 화면에서 품목 수를 보여 주고, 담기 화면에서 직접 더 담을 수 있다)
 */
export function receiptDrafts(receipt: Receipt, ingredients: ItemPreset[] = [], selected?: ReadonlySet<number>): ItemDraft[] {
  const drafts: ItemDraft[] = []
  for (const item of receipt.items) {
    if (selected ? !selected.has(item.id) : item.excluded) continue
    const name = item.name.trim()
    const same = drafts.find((d) => d.name === name)
    if (same) {
      if (same.unit === item.unit) same.quantity = round2(same.quantity + item.quantity)
      continue
    }
    const known = findItem(name, ingredients)
    drafts.push({
      name,
      category: item.category,
      unit: item.unit,
      location: known?.location ?? defaultLocation(item.category),
      quantity: item.quantity,
    })
  }
  return drafts
}

const round2 = (n: number) => Math.round(n * 100) / 100
