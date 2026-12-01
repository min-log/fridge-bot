import type { ItemCategory } from '../api/types'

/** 냉장고 선반과 목록에 그리는 재료 모양. 사진 대신 카테고리별 색과 모양만 쓴다 */
const looks: Record<ItemCategory, { color: string; w: number; h: number; radius: string }> = {
  VEGETABLE: { color: '#5fae6e', w: 30, h: 32, radius: '50% 50% 30% 30%' },
  FRUIT: { color: '#e8826b', w: 28, h: 28, radius: '50%' },
  MEAT: { color: '#e3a39a', w: 40, h: 22, radius: '40% 60% 50% 50%' },
  SEAFOOD: { color: '#9cb8c9', w: 42, h: 20, radius: '50% 40% 40% 50%' },
  EGG: { color: '#efe0c8', w: 22, h: 28, radius: '50% 50% 50% 50% / 60% 60% 40% 40%' },
  DAIRY: { color: '#ffffff', w: 22, h: 40, radius: '5px 5px 3px 3px' },
  TOFU_BEAN: { color: '#f4efe2', w: 38, h: 24, radius: '5px' },
  PROCESSED: { color: '#d9a066', w: 36, h: 26, radius: '6px' },
  SIDE_DISH: { color: '#d86a5a', w: 36, h: 30, radius: '7px' },
  SAUCE: { color: '#7a4b35', w: 20, h: 40, radius: '6px 6px 4px 4px' },
  GRAIN: { color: '#e9dcc0', w: 34, h: 30, radius: '8px 8px 4px 4px' },
  BEVERAGE: { color: '#bcd7e6', w: 20, h: 44, radius: '6px 6px 4px 4px' },
  FROZEN_FOOD: { color: '#dfe7ee', w: 38, h: 26, radius: '10px 10px 6px 6px' },
  ETC: { color: '#d4d4cf', w: 30, h: 28, radius: '6px' },
}

export function itemLook(category: ItemCategory) {
  return looks[category]
}
