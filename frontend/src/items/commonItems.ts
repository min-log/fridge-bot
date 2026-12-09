import type { ItemCategory, QuantityUnit, StorageLocation } from '../api/types'
import commonItems from './commonItems.json'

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

type RawIngredient = { n: string; c: ItemCategory; u: QuantityUnit; l: StorageLocation; a?: string; w?: number }

const toPreset = (i: RawIngredient): ItemPreset => ({ name: i.n, category: i.c, unit: i.u, location: i.l, alias: i.a, weight: i.w })

/**
 * 재료 담기 화면에서 이름을 칠 때 고를 수 있는 흔한 재료. 카테고리·단위·보관 위치를 미리 채워 준다.
 * 앞쪽 몇 개는 "자주 담는 재료"로 바로 보여 준다 (사용 통계가 아니라 고정 목록).
 * 백엔드도 영수증 품목의 분류를 맞출 때 같은 파일을 쓴다 (ADR 0024)
 */
export const COMMON_ITEMS: ItemPreset[] = (commonItems as RawIngredient[]).map(toPreset)

export const FREQUENT_COUNT = 6

/**
 * 공공데이터(전국통합식품영양성분정보 원재료성식품)로 만든 재료 목록. tools/ingredient-data/build.py가 만든다.
 * 크기가 있어서 검색할 때 따로 불러온다
 */
export async function loadIngredients(): Promise<ItemPreset[]> {
  const { default: raw } = (await import('./ingredients.json')) as { default: RawIngredient[] }
  return raw.map((i) => ({ ...toPreset(i), weight: i.w ?? 1 }))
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
