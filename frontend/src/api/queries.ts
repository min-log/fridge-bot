import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { api } from './client'
import type {
  AddedFromRecipe, AiUsage, ConfirmItem, DiscardReason, ExpiryEstimate, Household, InventoryItem, ItemCategory, Me, MenuResolved, MenuSearchResult, MenuStatus, MonthlySpending, MonthlyStats, NewItem,
  Receipt, ReceiptAccepted,
  ReceiptConfirmed, RecipeDetail, Recommendation, RecipePage, ShoppingItem, ShoppingList, StorageLocation, StoredFromShopping,
} from './types'

export const keys = {
  me: ['me'] as const,
  household: ['household'] as const,
  items: (location?: StorageLocation) => ['items', location ?? 'ALL'] as const,
  allItems: ['items'] as const,
  receipt: (id: number) => ['receipt', id] as const,
  spending: (month: string) => ['spending', month] as const,
  aiUsage: (month: string) => ['ai-usage', month] as const,
  monthlyStats: (months: number) => ['stats', 'monthly', months] as const,
  recipes: (q: string) => ['recipes', q] as const,
  recipe: (id: number) => ['recipe', id] as const,
  savedRecipes: ['recipes-saved'] as const,
  shopping: ['shopping'] as const,
  todayRecommendations: ['recommendations-today'] as const,
}

export function useMe() {
  return useQuery({ queryKey: keys.me, queryFn: () => api<Me>('GET', '/api/me') })
}

/** 등록 화면에 미리 보여 줄 유통기한. 이름을 칠 때마다 바뀌면 이전 값을 유지한다 */
export function useExpiryEstimate(name: string, category: ItemCategory, location: StorageLocation) {
  const params = new URLSearchParams({ name, category, location })
  return useQuery({
    queryKey: ['expiry-estimate', name, category, location],
    queryFn: () => api<ExpiryEstimate>('GET', `/api/items/expiry-estimate?${params}`),
    placeholderData: keepPreviousData,
    staleTime: Infinity,
  })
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

function useItemMutation<V, R>(fn: (v: V) => Promise<R>) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    // 성공이든 409 충돌이든 목록을 최신으로 맞춘다
    onSettled: () => qc.invalidateQueries({ queryKey: keys.allItems }),
  })
}


/** 여러 재료를 한 번에 담는다. 서버가 한 트랜잭션으로 처리해 하나라도 실패하면 아무것도 담지 않는다 */
export const useCreateItems = () =>
  useItemMutation((items: NewItem[]) => api<InventoryItem[]>('POST', '/api/items/bulk', { items }))

/** 바꿀 값만 보낸다. expiresOn을 보내지 않으면 서버가 정한 날짜(추정이면 다시 추정)를 둔다 */
export const useUpdateItem = () =>
  useItemMutation(({ item, changes }: { item: InventoryItem; changes: Partial<NewItem> }) =>
    api<InventoryItem>('PATCH', `/api/items/${item.id}`, { version: item.version, ...changes }),
  )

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

/** 인식 중(UPLOADED·PARSING)이면 2초마다 다시 읽는다. 인식은 서버에서 따로 돈다 (ADR 0016) */
export function useReceipt(id: number) {
  return useQuery({
    queryKey: keys.receipt(id),
    queryFn: () => api<Receipt>('GET', `/api/receipts/${id}`),
    refetchInterval: (query) => {
      const status = query.state.data?.status
      return status === 'UPLOADED' || status === 'PARSING' ? 2000 : false
    },
  })
}

export const useUploadReceipt = () =>
  useMutation({
    mutationFn: (image: File) => {
      const form = new FormData()
      form.append('image', image)
      return api<ReceiptAccepted>('POST', '/api/receipts', form)
    },
  })

/** 최근 months달의 식비·버린 비율 */
export function useMonthlyStats(months: number) {
  return useQuery({
    queryKey: keys.monthlyStats(months),
    queryFn: () => api<MonthlyStats>('GET', `/api/stats/monthly?months=${months}`),
    placeholderData: keepPreviousData,
  })
}

/** month 예: 2026-12. 우리 가구의 AI 사용량 */
export function useAiUsage(month: string) {
  return useQuery({
    queryKey: keys.aiUsage(month),
    queryFn: () => api<AiUsage>('GET', `/api/ai-usage?month=${month}`),
    placeholderData: keepPreviousData,
  })
}

/** month 예: 2026-12. 이전 달로 넘겨도 앞 결과를 보여 주며 불러온다 */
export function useSpending(month: string) {
  return useQuery({
    queryKey: keys.spending(month),
    queryFn: () => api<MonthlySpending>('GET', `/api/spending?month=${month}`),
    placeholderData: keepPreviousData,
  })
}

/** 확정: 고른 재료를 재고에 담고 영수증을 지출로 잡는다 (한 번만, 다시 보내도 결과가 같다) */
export function useConfirmReceipt() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ id, version, items }: { id: number; version: number; items: ConfirmItem[] }) =>
      api<ReceiptConfirmed>('POST', `/api/receipts/${id}/confirm`, { version, items }),
    onSuccess: (confirmed) => qc.setQueryData(keys.receipt(confirmed.receipt.id), confirmed.receipt),
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: keys.allItems }), qc.invalidateQueries({ queryKey: ['spending'] })]),
  })
}

export function useRetryReceipt(id: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => api<ReceiptAccepted>('POST', `/api/receipts/${id}/retry`),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.receipt(id) }),
  })
}

/** 레시피 이름으로 찾기. 20개씩 더 불러온다. 냉장고가 바뀌면 있는 재료 수가 달라지므로 재고와 함께 새로 읽는다 */
export function useRecipes(q: string) {
  return useInfiniteQuery({
    queryKey: keys.recipes(q),
    queryFn: ({ pageParam }) => api<RecipePage>('GET', `/api/recipes?q=${encodeURIComponent(q)}&page=${pageParam}`),
    initialPageParam: 0,
    getNextPageParam: (last, pages) => (last.hasNext ? pages.length : undefined),
    placeholderData: keepPreviousData,
  })
}

export function useRecipe(id: number) {
  return useQuery({
    queryKey: keys.recipe(id),
    queryFn: () => api<RecipeDetail>('GET', `/api/recipes/${id}`),
  })
}

/** 질문으로 메뉴 찾기 (네이버 검색 + AI). 같은 질문은 서버가 하루 캐시한다 */
export function useMenuSearch() {
  return useMutation({
    mutationFn: (question: string) => api<MenuSearchResult>('POST', '/api/menus/search', { question }),
  })
}

/** 메뉴 하나 → 우리 레시피, 새로 정리한 레시피, 또는 검색 링크만. 새로 정리했으면 레시피 목록을 다시 읽는다 */
/** 메뉴를 정리하기 시작한 때. 화면을 나갔다 와도 진행 막대가 처음부터 다시 차지 않게 메뉴 이름마다 둔다 */
const resolveStartedAt = new Map<string, number>()

/**
 * 메뉴의 레시피를 찾고, 없으면 AI가 정리한다 (오래 걸린다).
 * 쿼리로 두어 StrictMode에서 두 번 그려도 한 번만 부르고, 화면을 나갔다 와도 결과를 이어 받는다.
 * 실패해도 다시 부르지 않는다: 정리는 일일 한도를 쓰기 때문이다
 */
export function useMenuRecipe(menuName: string) {
  const qc = useQueryClient()
  const query = useQuery({
    queryKey: ['menu-recipe', menuName],
    queryFn: async () => {
      resolveStartedAt.set(menuName, Date.now())
      const resolved = await api<MenuResolved>('POST', '/api/menus/resolve', { menuName })
      if (resolved.generated) void qc.invalidateQueries({ queryKey: ['recipes'] })
      return resolved
    },
    retry: false,
    staleTime: Infinity,
    gcTime: 5 * 60_000,
    refetchOnWindowFocus: false,
  })
  // 아직 부르기 전(첫 그리기)에는 화면에 온 때를 쓴다
  const [mountedAt] = useState(() => Date.now())
  return { ...query, startedAt: resolveStartedAt.get(menuName) ?? mountedAt }
}

/** "별로였어요": AI가 정리한 레시피를 숨긴다 */
export function useReportRecipe(id: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => api<void>('POST', `/api/recipes/${id}/report`),
    onSuccess: () => Promise.all([qc.removeQueries({ queryKey: keys.recipe(id) }), qc.invalidateQueries({ queryKey: ['recipes'] })]),
  })
}

/** 우리 가구가 찜한 레시피 (최근 찜한 것 먼저, 20개씩) */
export function useSavedRecipes() {
  return useInfiniteQuery({
    queryKey: keys.savedRecipes,
    queryFn: ({ pageParam }) => api<RecipePage>('GET', `/api/recipes/saved?page=${pageParam}`),
    initialPageParam: 0,
    getNextPageParam: (last, pages) => (last.hasNext ? pages.length : undefined),
  })
}

/** 찜하기·취소. 하트를 바로 바꾸고, 실패하면 되돌린다 */
export function useToggleSaved(id: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (saved: boolean) => api<void>(saved ? 'PUT' : 'DELETE', `/api/recipes/${id}/saved`),
    onMutate: async (saved) => {
      await qc.cancelQueries({ queryKey: keys.recipe(id) })
      const before = qc.getQueryData<RecipeDetail>(keys.recipe(id))
      if (before) qc.setQueryData<RecipeDetail>(keys.recipe(id), { ...before, saved })
      return { before }
    },
    onError: (_error, _saved, context) => {
      if (context?.before) qc.setQueryData(keys.recipe(id), context.before)
    },
    onSettled: () => qc.invalidateQueries({ queryKey: keys.savedRecipes }),
  })
}

/** 장보기 목록 (가구 단위) */
export function useShoppingList() {
  return useQuery({ queryKey: keys.shopping, queryFn: () => api<ShoppingList>('GET', '/api/shopping-items') })
}

/** 장보기가 바뀌면 레시피 화면의 "장보기" 표시도 바뀐다 */
const afterShoppingChange = (qc: ReturnType<typeof useQueryClient>) =>
  Promise.all([qc.invalidateQueries({ queryKey: keys.shopping }), qc.invalidateQueries({ queryKey: ['recipe'] })])

/** 레시피에서 냉장고에 없는 재료를 장보기에 담는다 */
export function useAddFromRecipe(recipeId: number) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => api<AddedFromRecipe>('POST', `/api/recipes/${recipeId}/cook`),
    onSuccess: () => afterShoppingChange(qc),
  })
}

export function useAddShoppingItem() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api<ShoppingItem>('POST', '/api/shopping-items', { name }),
    onSuccess: () => afterShoppingChange(qc),
  })
}

/** 산 것으로 체크 / 취소. 냉장고에는 아직 넣지 않는다 (ADR 0026) */
export function useToggleBought() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ item, bought }: { item: ShoppingItem; bought: boolean }) =>
      api<ShoppingItem>('POST', `/api/shopping-items/${item.id}/${bought ? 'check' : 'uncheck'}`, { version: item.version }),
    onSettled: () => afterShoppingChange(qc),
  })
}

/** 산 것을 냉장고에 넣고 장보기 목록에서 뺀다 */
export function useStoreBought() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (items: ShoppingItem[]) =>
      api<StoredFromShopping>('POST', '/api/shopping-items/store', { items: items.map(({ id, version }) => ({ id, version })) }),
    onSettled: () => Promise.all([afterShoppingChange(qc), qc.invalidateQueries({ queryKey: keys.allItems })]),
  })
}

export function useDeleteShoppingItem() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (item: ShoppingItem) => api<void>('DELETE', `/api/shopping-items/${item.id}?version=${item.version}`),
    onSettled: () => afterShoppingChange(qc),
  })
}

/** 메뉴 찾기를 지금 쓸 수 있는지. 오늘 검색 한도를 다 쓰면 닫힌다 (자정에 다시 열림) */
export const menuStatusKey = ['menu-status'] as const
export function useMenuStatus() {
  return useQuery({ queryKey: menuStatusKey, queryFn: () => api<MenuStatus>('GET', '/api/menus/status'), staleTime: 60_000 })
}

/** 오늘 받은 냉장고 재료 추천 (홈에 하루 동안 보여 줌). AI를 부르지 않는다 */
export function useTodayRecommendations() {
  return useQuery({
    queryKey: keys.todayRecommendations,
    queryFn: () => api<{ items: Recommendation[] }>('GET', '/api/recommendations/today').then((r) => r.items),
  })
}
