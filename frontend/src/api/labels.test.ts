import { describe, expect, it } from 'vitest'
import { daysLeftLabel } from './labels'

describe('daysLeftLabel', () => {
  it.each([
    [3, 'D-3'],
    [0, 'D-day'],
    [-2, '2일 지남'],
  ])('%i일 → %s', (days, label) => {
    expect(daysLeftLabel(days)).toBe(label)
  })
})
