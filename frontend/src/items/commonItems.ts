import type { ItemCategory, QuantityUnit, StorageLocation } from '../api/types'

export interface ItemPreset {
  name: string
  category: ItemCategory
  unit: QuantityUnit
  location: StorageLocation
  /** 검색용 다른 이름 (예: 새송이버섯 ↔ 큰느타리버섯) */
  alias?: string
  /** 원본 데이터에서 조사된 행 수. 흔한 재료일수록 크다 (검색 순서용) */
  weight?: number
}

const p = (name: string, category: ItemCategory, unit: QuantityUnit = 'PIECE', location: StorageLocation = 'FRIDGE'): ItemPreset => ({
  name,
  category,
  unit,
  location,
})

/**
 * 재료 담기 화면에서 이름을 칠 때 고를 수 있는 흔한 재료. 카테고리·단위·보관 위치를 미리 채워 준다.
 * 앞쪽 몇 개는 "자주 담는 재료"로 바로 보여 준다 (사용 통계가 아니라 고정 목록)
 */
export const COMMON_ITEMS: ItemPreset[] = [
  p('계란', 'EGG'),
  p('두부', 'TOFU_BEAN'),
  p('대파', 'VEGETABLE', 'BUNCH'),
  p('양파', 'VEGETABLE', 'PIECE', 'PANTRY'),
  p('우유', 'DAIRY'),
  p('돼지고기', 'MEAT', 'G'),
  p('김치', 'SIDE_DISH', 'PACK'),
  p('마늘', 'VEGETABLE', 'G'),
  p('감자', 'VEGETABLE', 'PIECE', 'PANTRY'),
  p('당근', 'VEGETABLE'),
  p('애호박', 'VEGETABLE'),
  p('버섯', 'VEGETABLE', 'PACK'),
  p('콩나물', 'VEGETABLE', 'BAG'),
  p('시금치', 'VEGETABLE', 'BUNCH'),
  p('상추', 'VEGETABLE', 'BAG'),
  p('오이', 'VEGETABLE'),
  p('토마토', 'VEGETABLE'),
  p('고추', 'VEGETABLE', 'BAG'),
  p('사과', 'FRUIT'),
  p('바나나', 'FRUIT', 'PIECE', 'PANTRY'),
  p('소고기', 'MEAT', 'G'),
  p('닭고기', 'MEAT', 'G'),
  p('베이컨', 'PROCESSED', 'PACK'),
  p('햄', 'PROCESSED', 'PACK'),
  p('어묵', 'PROCESSED', 'PACK'),
  p('고등어', 'SEAFOOD', 'PIECE', 'FREEZER'),
  p('새우', 'SEAFOOD', 'BAG', 'FREEZER'),
  p('오징어', 'SEAFOOD', 'PIECE', 'FREEZER'),
  p('순두부', 'TOFU_BEAN'),
  p('치즈', 'DAIRY', 'PACK'),
  p('요거트', 'DAIRY'),
  p('버터', 'DAIRY'),
  p('만두', 'FROZEN_FOOD', 'BAG', 'FREEZER'),
  p('떡', 'GRAIN', 'BAG'),
  p('쌀', 'GRAIN', 'KG', 'PANTRY'),
  p('라면', 'PROCESSED', 'PIECE', 'PANTRY'),
  p('간장', 'SAUCE', 'PIECE', 'PANTRY'),
  p('고추장', 'SAUCE'),
  p('된장', 'SAUCE'),
]

export const FREQUENT_COUNT = 6

type RawIngredient = { n: string; c: ItemCategory; u: QuantityUnit; l: StorageLocation; a?: string; w?: number }

/**
 * 공공데이터(전국통합식품영양성분정보 원재료성식품)로 만든 재료 목록. tools/ingredient-data/build.py가 만든다.
 * 크기가 있어서 검색할 때 따로 불러온다
 */
export async function loadIngredients(): Promise<ItemPreset[]> {
  const { default: raw } = (await import('./ingredients.json')) as { default: RawIngredient[] }
  return raw.map((i) => ({ name: i.n, category: i.c, unit: i.u, location: i.l, alias: i.a, weight: i.w ?? 1 }))
}

const compact = (s: string) => s.replace(/\s+/g, '')

/**
 * 띄어쓰기를 무시하고 이름(또는 별칭)에 검색어가 들어간 재료.
 * 이름이 같은 것 → 검색어로 시작하는 것 → 들어간 것 순. 같은 순위면 흔한 재료(COMMON_ITEMS),
 * 원본에서 많이 조사된 재료(weight), 짧은 이름 순으로 둔다
 */
export function searchItems(query: string, more: ItemPreset[] = [], limit = 8): ItemPreset[] {
  const q = compact(query)
  if (!q) return []
  const seen = new Set<string>()
  const scored: { preset: ItemPreset; score: number[] }[] = []
  ;[...COMMON_ITEMS, ...more].forEach((preset, order) => {
    const key = compact(preset.name)
    if (seen.has(key)) return
    seen.add(key)
    const names = [key, ...(preset.alias ? [compact(preset.alias)] : [])]
    const rank = Math.min(...names.map((n) => (n === q ? 0 : n.startsWith(q) ? 1 : n.includes(q) ? 2 : 9)))
    if (rank === 9) return
    const common = order < COMMON_ITEMS.length ? 0 : 1
    scored.push({ preset, score: [rank, common, -(preset.weight ?? 1), key.length] })
  })
  return scored
    .sort((a, b) => a.score.reduce((diff, v, i) => diff || v - b.score[i], 0))
    .slice(0, limit)
    .map((s) => s.preset)
}

/** 직접 담기 화면(/items/new)에 미리 채울 값 */
export function newItemPath(preset: Partial<ItemPreset> & { name: string }): string {
  const params = new URLSearchParams()
  for (const key of ['name', 'category', 'unit', 'location'] as const) {
    const value = preset[key]
    if (value) params.set(key, value)
  }
  return `/items/new?${params}`
}

/** 이름(띄어쓰기 무시)이나 별칭이 똑같은 재료. 흔한 재료 목록을 먼저 본다 */
export function findItem(name: string, more: ItemPreset[] = []): ItemPreset | undefined {
  const q = compact(name)
  if (!q) return undefined
  return [...COMMON_ITEMS, ...more].find((p) => compact(p.name) === q || (p.alias !== undefined && compact(p.alias) === q))
}
