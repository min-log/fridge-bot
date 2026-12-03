import type { ItemCategory, Receipt, StorageLocation } from '../api/types'
import { findItem, type ItemPreset } from './commonItems'
import type { ItemDraft } from './ItemSheet'

/** 영수증에서 재료 담기 화면으로 넘기는 값 (라우터 state) */
export interface ReceiptHandoff {
  receiptId: number
  storeName: string | null
  /** 영수증의 구매일. 담을 때 같이 보내 유통기한을 이 날짜 기준으로 추정하게 한다 */
  purchasedOn: string | null
  drafts: ItemDraft[]
}

/** 재료 목록에 없는 이름의 보관 위치. 대부분 냉장, 냉동식품은 냉동, 곡물은 실온 */
const defaultLocation = (category: ItemCategory): StorageLocation =>
  category === 'FROZEN_FOOD' ? 'FREEZER' : category === 'GRAIN' ? 'PANTRY' : 'FRIDGE'

/**
 * 읽은 품목 중 재고에 넣을 것(재고 제외가 아닌 것)을 담기 목록의 재료로 바꾼다.
 * 분류·양·단위는 영수증 값을 그대로 쓰고, 영수증에 없는 보관 위치는 이름이 같은 재료에서 가져온다.
 * 담기 목록은 이름으로 구분하므로 같은 이름은 한 재료로 둔다. 단위가 같으면 양을 더하고, 다르면 먼저 나온 것만 남긴다
 * (영수증 화면에서 품목 수를 보여 주고, 담기 화면에서 직접 더 담을 수 있다)
 */
export function receiptDrafts(receipt: Receipt, ingredients: ItemPreset[] = []): ItemDraft[] {
  const drafts: ItemDraft[] = []
  for (const item of receipt.items) {
    if (item.excluded) continue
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
