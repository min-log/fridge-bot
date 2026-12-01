import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from './client'
import type { DiscardReason, Household, InventoryItem, Me, NewItem, StorageLocation } from './types'

export const keys = {
  me: ['me'] as const,
  household: ['household'] as const,
  items: (location?: StorageLocation) => ['items', location ?? 'ALL'] as const,
  allItems: ['items'] as const,
}

export function useMe() {
  return useQuery({ queryKey: keys.me, queryFn: () => api<Me>('GET', '/api/me') })
}

export function useHousehold(enabled = true) {
  return useQuery({
    queryKey: keys.household,
    queryFn: () => api<Household>('GET', '/api/households/me'),
    enabled,
  })
}

export function useItems(location?: StorageLocation) {
  return useQuery({
    queryKey: keys.items(location),
    queryFn: () => api<InventoryItem[]>('GET', location ? `/api/items?location=${location}` : '/api/items'),
  })
}

/** 가구 생성·참여 후에는 내 정보(소속 가구)와 가구 정보를 다시 읽는다 */
function useHouseholdMutation<V>(fn: (v: V) => Promise<Household>) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: (household) => {
      qc.setQueryData(keys.household, household)
      return qc.invalidateQueries({ queryKey: keys.me })
    },
  })
}

export const useCreateHousehold = () =>
  useHouseholdMutation((name: string) => api<Household>('POST', '/api/households', { name }))

export const useJoinHousehold = () =>
  useHouseholdMutation((inviteCode: string) => api<Household>('POST', '/api/households/join', { inviteCode }))

export const useRegenerateInviteCode = () =>
  useHouseholdMutation(() => api<Household>('POST', '/api/households/invite-code'))

function useItemMutation<V>(fn: (v: V) => Promise<unknown>) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    // 성공이든 409 충돌이든 목록을 최신으로 맞춘다
    onSettled: () => qc.invalidateQueries({ queryKey: keys.allItems }),
  })
}

export const useCreateItem = () => useItemMutation((item: NewItem) => api<InventoryItem>('POST', '/api/items', { ...item }))

export const useConsumeItem = () =>
  useItemMutation(({ item, quantity }: { item: InventoryItem; quantity: number }) =>
    api<InventoryItem>('POST', `/api/items/${item.id}/consume`, { quantity, version: item.version }),
  )

export const useDiscardItem = () =>
  useItemMutation(({ item, reason }: { item: InventoryItem; reason: DiscardReason }) =>
    api<InventoryItem>('POST', `/api/items/${item.id}/discard`, { reason, version: item.version }),
  )

export const useDeleteItem = () =>
  useItemMutation((item: InventoryItem) => api<void>('DELETE', `/api/items/${item.id}?version=${item.version}`))
