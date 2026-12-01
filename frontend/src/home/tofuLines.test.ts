import { describe, expect, it } from 'vitest'
import { item } from '../test/server'
import { EMPTY_LINE, FRESH_LINE, tofuBubble } from './tofuLines'

describe('두부 말풍선', () => {
  it('3일 안에 먹어야 할 재료를 임박순으로 보여준다', () => {
    const bubble = tofuBubble(
      [item({ id: 1, name: '두부', daysLeft: 1 }), item({ id: 2, name: '우유', daysLeft: 3 }), item({ id: 3, name: '김치', daysLeft: 20 })],
      'closed',
    )
    expect(bubble).toEqual({
      kind: 'urgent',
      items: [
        { id: 1, name: '두부', badge: 'D-1', danger: true },
        { id: 2, name: '우유', badge: 'D-3', danger: false },
      ],
    })
  })

  it('급한 재료가 없거나 냉장고가 비면 다른 말을 한다', () => {
    expect(tofuBubble([item({ daysLeft: 4 })], 'closed')).toEqual({ kind: 'line', text: FRESH_LINE })
    expect(tofuBubble([], 'closed')).toEqual({ kind: 'line', text: EMPTY_LINE })
  })

  it('문을 열면 가장 급한 재료를 먼저 먹으라고 한다', () => {
    expect(tofuBubble([item({ name: '시금치', daysLeft: 2 })], 'open')).toEqual({ kind: 'line', text: '시금치 먼저 먹어 주세요' })
    expect(tofuBubble([item({ name: '두부', daysLeft: 1 })], 'open')).toEqual({ kind: 'line', text: '저 내일까지예요. 오늘 먹어 주세요' })
    expect(tofuBubble([item({ name: '우유', daysLeft: -2 })], 'open')).toEqual({ kind: 'line', text: '우유, 기한이 지났어요. 확인해 주세요' })
  })
})
