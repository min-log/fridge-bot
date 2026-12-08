import { describe, expect, it } from 'vitest'
import type { Receipt, ReceiptItem } from '../api/types'
import { receiptDrafts } from './receiptDrafts'

const line = (id: number, overrides: Partial<ReceiptItem>): ReceiptItem => ({
  id,
  rawName: '원래 이름',
  name: '두부',
  category: 'TOFU_BEAN',
  quantity: 1,
  unit: 'PIECE',
  unitPrice: null,
  amount: 1000,
  excluded: false,
  ...overrides,
})

const receipt = (items: ReceiptItem[]): Receipt => ({
  id: 7,
  status: 'PARSED',
  failureReason: null,
  storeName: null,
  purchasedOn: '2026-12-01',
  totalAmount: null,
  itemsTotal: 0,
  totalMismatch: false,
  items,
  editedAt: null,
  version: 0,
  confirmedAt: null,
  createdAt: '2026-12-02T10:00:00Z',
})

describe('receiptDrafts', () => {
  it('재고 제외 품목은 빼고, 분류·양·단위는 영수증 값을 쓴다', () => {
    const drafts = receiptDrafts(
      receipt([
        line(1, { name: ' 우유 ', category: 'DAIRY', quantity: 2 }),
        line(2, { name: '종량제봉투', category: 'ETC', excluded: true }),
      ]),
    )
    expect(drafts).toEqual([{ name: '우유', category: 'DAIRY', unit: 'PIECE', location: 'FRIDGE', quantity: 2 }])
  })

  it('고른 품목(id)을 주면 재고 제외 여부와 상관없이 그 품목만 쓴다', () => {
    const drafts = receiptDrafts(
      receipt([
        line(1, { name: '우유', category: 'DAIRY' }),
        line(2, { name: '마늘', category: 'ETC', excluded: true }),
      ]),
      [],
      new Set([2]),
    )
    expect(drafts.map((d) => d.name)).toEqual(['마늘'])
  })

  it('보관 위치는 이름이 같은 재료에서 가져오고, 없으면 분류로 정한다', () => {
    const drafts = receiptDrafts(
      receipt([
        line(1, { name: '양파', category: 'VEGETABLE' }),
        line(2, { name: '수제만두', category: 'FROZEN_FOOD' }),
        line(3, { name: '현미', category: 'GRAIN', unit: 'KG' }),
        line(4, { name: '무화과잼', category: 'SAUCE' }),
      ]),
      [{ name: '무화과잼', category: 'SAUCE', unit: 'PIECE', location: 'PANTRY' }],
    )
    expect(drafts.map((d) => [d.name, d.location])).toEqual([
      ['양파', 'PANTRY'],
      ['수제만두', 'FREEZER'],
      ['현미', 'PANTRY'],
      ['무화과잼', 'PANTRY'],
    ])
  })

  it('같은 이름·단위는 양을 더하고, 단위가 다르면 먼저 나온 것만 남긴다', () => {
    const drafts = receiptDrafts(
      receipt([
        line(1, { name: '두부', quantity: 1 }),
        line(2, { name: '두부', quantity: 1.5 }),
        line(3, { name: '두부', unit: 'PACK', quantity: 3 }),
      ]),
    )
    expect(drafts).toEqual([{ name: '두부', category: 'TOFU_BEAN', unit: 'PIECE', location: 'FRIDGE', quantity: 2.5 }])
  })
})
