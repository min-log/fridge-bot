import { daysLeftLabel } from '../api/labels'
import type { InventoryItem } from '../api/types'

/** 이 날수 이하로 남은 재료를 "곧 먹어야 하는" 재료로 본다 */
export const URGENT_DAYS = 3

export type DoorPhase = 'closed' | 'walking' | 'reaching' | 'opening' | 'open'

export type Bubble =
  | { kind: 'urgent'; items: { id: number; name: string; badge: string; danger: boolean }[] }
  | { kind: 'line'; text: string }

export const FRESH_LINE = '다 싱싱해요! 오늘은 먹고 싶은 거 골라요'
export const EMPTY_LINE = '냉장고가 텅 비었어요. 영수증 찍어서 채워 볼까요?'

/** 두부 캐릭터의 말풍선. items는 유통기한이 가까운 순서로 온다 */
export function tofuBubble(items: InventoryItem[], phase: DoorPhase): Bubble {
  const urgent = items.filter((i) => i.daysLeft <= URGENT_DAYS)

  if (phase === 'walking') return { kind: 'line', text: '잠깐만요' }
  if (phase === 'reaching') return { kind: 'line', text: '영차' }
  if (phase === 'opening') return { kind: 'line', text: '짠' }

  if (items.length === 0) return { kind: 'line', text: EMPTY_LINE }
  if (urgent.length === 0) return { kind: 'line', text: FRESH_LINE }

  if (phase === 'open') {
    const first = urgent[0]
    if (first.daysLeft < 0) return { kind: 'line', text: `${first.name}, 기한이 지났어요. 확인해 주세요` }
    if (first.name.includes('두부')) {
      const when = first.daysLeft === 0 ? '오늘' : first.daysLeft === 1 ? '내일' : null
      return { kind: 'line', text: when ? `저 ${when}까지예요. 오늘 먹어 주세요` : '저 먼저 먹어 주세요' }
    }
    return { kind: 'line', text: `${first.name} 먼저 먹어 주세요` }
  }

  return {
    kind: 'urgent',
    items: urgent.slice(0, 4).map((i) => ({ id: i.id, name: i.name, badge: daysLeftLabel(i.daysLeft), danger: i.daysLeft <= 1 })),
  }
}
