import type { QueryClient } from '@tanstack/react-query'

/**
 * 메뉴 추천 대화는 레시피를 보고 돌아와도 남게 쿼리 캐시에 둔다.
 * 창을 닫으면(냉장고로 돌아가면) 지워서, 다시 열면 새 대화로 시작한다. 새로 고쳐도 사라진다
 */
export const CHAT_KEY = ['menu-chat'] as const

/** 메뉴 추천 대화를 지운다 (창을 닫을 때, 홈에서 새로 열 때) */
export function resetMenuChat(queryClient: QueryClient) {
  queryClient.removeQueries({ queryKey: CHAT_KEY, exact: true })
}
