import { describe, expect, it } from 'vitest'
import { loadIngredients, searchItems, type ItemPreset } from './commonItems'

const more = (name: string, alias?: string, weight = 1): ItemPreset => ({ name, category: 'VEGETABLE', unit: 'PIECE', location: 'FRIDGE', alias, weight })

describe('searchItems', () => {
  it('같은 이름 → 검색어로 시작 → 들어간 것 순이고, 같은 순위면 흔한 재료가 앞이다', () => {
    const names = searchItems('파', [more('쪽파'), more('파'), more('파슬리'), more('대파')]).map((p) => p.name)
    expect(names.slice(0, 3)).toEqual(['파', '파슬리', '대파'])
    expect(names).toContain('쪽파')
    expect(names.filter((n) => n === '대파')).toHaveLength(1)
  })

  it('같은 순위에서는 원본에서 많이 조사된 재료가 짧은 이름보다 앞이다', () => {
    const names = searchItems('버섯', [more('밤버섯'), more('표고버섯', undefined, 19), more('팽이버섯', undefined, 5)]).map((p) => p.name)
    expect(names).toEqual(['버섯', '표고버섯', '팽이버섯', '밤버섯'])
  })

  it('띄어쓰기를 무시하고, 별칭으로도 찾는다', () => {
    expect(searchItems('돼지 삼겹', [more('돼지 삼겹살')]).map((p) => p.name)).toEqual(['돼지 삼겹살'])
    expect(searchItems('큰느타리', [more('새송이버섯', '큰느타리버섯')]).map((p) => p.name)).toEqual(['새송이버섯'])
  })

  it('빈 검색어는 결과가 없다', () => {
    expect(searchItems('  ', [more('파')])).toEqual([])
  })
})

describe('loadIngredients', () => {
  it('공공데이터 재료 목록을 앱 형식으로 바꾸고, 이름이 겹치지 않는다', async () => {
    const list = await loadIngredients()
    expect(list.length).toBeGreaterThan(500)
    expect(new Set(list.map((i) => i.name.replace(/\s+/g, ''))).size).toBe(list.length)
    expect(list.find((i) => i.name === '돼지 삼겹살')).toMatchObject({ category: 'MEAT', unit: 'G', location: 'FRIDGE' })
  })
})
