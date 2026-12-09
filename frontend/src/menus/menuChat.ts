import type { QueryClient } from '@tanstack/react-query'

/**
 * 메뉴 추천 대화는 레시피를 보고 돌아와도 남게 쿼리 캐시에 둔다.
 * 창을 닫으면(냉장고로 돌아가면) 지워서, 다시 열면 새 대화로 시작한다. 새로 고쳐도 사라진다
 */
export const CHAT_KEY = ['menu-chat'] as const

/** 냉장고 대화에서 넘어왔으면 닫을 때 그 대화로 돌아간다 */
export const CHAT_BACK_KEY = ['menu-chat-back'] as const

/** 냉장고 대화에서 "메뉴 추천에서 찾아보기"로 넘길 때 링크 state */
export interface MenuStart {
  ask: string
}

export const askMenus = (ask: string): MenuStart => ({ ask })

export function menuStartFrom(state: unknown): string | undefined {
  const ask = (state as Partial<MenuStart> | null)?.ask
  return typeof ask === 'string' && ask.trim().length >= 2 ? ask.trim() : undefined
}

/** 메뉴 추천 대화를 지운다 (창을 닫을 때, 홈에서 새로 열 때) */
export function resetMenuChat(queryClient: QueryClient) {
  queryClient.removeQueries({ queryKey: CHAT_KEY, exact: true })
  queryClient.removeQueries({ queryKey: CHAT_BACK_KEY, exact: true })
}
