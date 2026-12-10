import type { AiFeature, DiscardReason, ItemCategory, QuantityUnit, StorageLocation } from './types'

export const categoryLabels: Record<ItemCategory, string> = {
  VEGETABLE: '채소', FRUIT: '과일', MEAT: '고기', SEAFOOD: '해산물', EGG: '달걀', DAIRY: '유제품',
  TOFU_BEAN: '두부·콩', PROCESSED: '가공식품', SIDE_DISH: '반찬', SAUCE: '양념·소스', GRAIN: '곡물',
  BEVERAGE: '음료', FROZEN_FOOD: '냉동식품', ETC: '기타',
}

export const locationLabels: Record<StorageLocation, string> = {
  FRIDGE: '냉장', FREEZER: '냉동', PANTRY: '실온',
}

export const unitLabels: Record<QuantityUnit, string> = {
  PIECE: '개', G: 'g', KG: 'kg', ML: 'ml', L: 'L', BAG: '봉', PACK: '팩', BUNCH: '묶음',
}

export const discardReasonLabels: Record<DiscardReason, string> = {
  EXPIRED: '유통기한 지남', SPOILED: '상함', OTHER: '기타',
}

export function entries<K extends string>(labels: Record<K, string>): [K, string][] {
  return Object.entries(labels) as [K, string][]
}

/** 남은 일수 표시: D-3, D-day, 2일 지남 */
export function daysLeftLabel(daysLeft: number): string {
  if (daysLeft > 0) return `D-${daysLeft}`
  if (daysLeft === 0) return 'D-day'
  return `${-daysLeft}일 지남`
}

export const aiFeatureLabels: Record<AiFeature, string> = {
  RECEIPT: '영수증 인식',
  CHAT: '냉장고 대화',
  RECOMMEND: '냉장고 재료로 추천',
  MENU: '메뉴 찾기',
  RECIPE_GEN: '레시피 정리',
  EMBED: '레시피 임베딩',
}
