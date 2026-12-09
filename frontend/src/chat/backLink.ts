/**
 * 대화에서 레시피로 갈 때 링크 state에 넣어, 레시피 화면의 뒤로 가기가 냉장고가 아닌 그 대화로 가게 한다.
 * 대화 내용은 쿼리 캐시에 남아 있어 돌아가면 그대로 보인다
 */
export interface BackState {
  back?: { to: string; label: string }
}

export const backToChat = (to: string): BackState => ({ back: { to, label: '대화로 돌아가기' } })

export function backFrom(state: unknown): BackState['back'] {
  const back = (state as BackState | null)?.back
  return back && typeof back.to === 'string' && back.to.startsWith('/') ? back : undefined
}
