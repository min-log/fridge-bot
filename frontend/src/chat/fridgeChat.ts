import type { QueryClient } from '@tanstack/react-query'
import type { ChatAnswer, RecommendationResult } from '../api/types'

/**
 * "오늘 뭐 해먹지?" 대화. 레시피를 보고 돌아와도 남게 쿼리 캐시에 두고, 창을 닫으면 지운다.
 * 대화 ID는 서버가 앞 내용을 기억하는 키라 새 대화마다 새로 만든다
 */
export const FRIDGE_CHAT_KEY = ['fridge-chat'] as const

export type FridgeMessage =
  | { id: number; role: 'user'; text: string }
  | { id: number; role: 'tofu'; status: 'pending' }
  | { id: number; role: 'tofu'; status: 'recommend'; result: RecommendationResult }
  | { id: number; role: 'tofu'; status: 'answer'; answer: ChatAnswer; done: number[] }
  | { id: number; role: 'tofu'; status: 'error'; text: string }

export interface FridgeChat {
  conversationId: string
  messages: FridgeMessage[]
}

export function newFridgeChat(): FridgeChat {
  return { conversationId: uuid(), messages: [] }
}

export function resetFridgeChat(queryClient: QueryClient) {
  queryClient.removeQueries({ queryKey: FRIDGE_CHAT_KEY, exact: true })
}

/** crypto.randomUUID는 https·localhost에서만 있어서 휴대폰으로 내 컴퓨터(http) 접속할 때를 위해 직접 만든다 */
function uuid(): string {
  const b = crypto.getRandomValues(new Uint8Array(16))
  b[6] = (b[6] & 0x0f) | 0x40
  b[8] = (b[8] & 0x3f) | 0x80
  const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('')
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`
}
