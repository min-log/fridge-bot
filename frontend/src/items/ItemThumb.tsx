import type { ItemCategory } from '../api/types'
import { itemLook } from '../home/itemLook'

/** 재료 모양 썸네일. 카테고리별 색·모양 (냉장고 화면과 같다) */
export default function ItemThumb({ category, size = 44, tone = 'gray' }: { category: ItemCategory; size?: number; tone?: 'gray' | 'white' }) {
  const look = itemLook(category)
  const scale = (size / 44) * 0.75
  return (
    <span
      className={`flex shrink-0 items-center justify-center rounded-xl ${tone === 'gray' ? 'bg-[#f4f4f2]' : 'bg-white'}`}
      style={{ width: size, height: size }}
      aria-hidden="true"
    >
      <span
        style={{ width: look.w * scale, height: look.h * scale, borderRadius: look.radius, background: look.color }}
        className="shadow-[inset_-3px_0_4px_rgba(0,0,0,0.1)]"
      />
    </span>
  )
}
