// 백엔드 응답 형태 (backend/.../*View.java, MeController 레코드와 맞춘다)

export type ItemCategory =
  | 'VEGETABLE' | 'FRUIT' | 'MEAT' | 'SEAFOOD' | 'EGG' | 'DAIRY' | 'TOFU_BEAN'
  | 'PROCESSED' | 'SIDE_DISH' | 'SAUCE' | 'GRAIN' | 'BEVERAGE' | 'FROZEN_FOOD' | 'ETC'
export type StorageLocation = 'FRIDGE' | 'FREEZER' | 'PANTRY'
export type QuantityUnit = 'PIECE' | 'G' | 'KG' | 'ML' | 'L' | 'BAG' | 'PACK' | 'BUNCH'
export type ItemStatus = 'ACTIVE' | 'CONSUMED' | 'DISCARDED' | 'DELETED'
export type DiscardReason = 'EXPIRED' | 'SPOILED' | 'OTHER'
export type HouseholdRole = 'OWNER' | 'MEMBER'

export interface Me {
  id: number
  nickname: string
  email: string | null
  provider: 'GOOGLE' | 'KAKAO'
  household: { id: number; name: string; role: HouseholdRole } | null
}

export interface Household {
  id: number
  name: string
  inviteCode: string
  inviteCodeExpiresAt: string
  members: { userId: number; nickname: string; role: HouseholdRole; joinedAt: string }[]
}

export interface InventoryItem {
  id: number
  name: string
  category: ItemCategory
  quantity: number
  unit: QuantityUnit
  location: StorageLocation
  purchasedOn: string
  expiresOn: string
  expiresOnEstimated: boolean
  daysLeft: number
  status: ItemStatus
  version: number
}

/** GET /api/items/expiry-estimate: 오늘 산 것으로 보고 추정한 유통기한 */
export interface ExpiryEstimate {
  expiresOn: string
  days: number
}

export interface NewItem {
  name: string
  category: ItemCategory
  quantity: number
  unit: QuantityUnit
  location: StorageLocation
  purchasedOn?: string
  expiresOn?: string
}

export interface TokenResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
}

export type ReceiptStatus = 'UPLOADED' | 'PARSING' | 'PARSED' | 'FAILED' | 'CONFIRMED'

/** backend ReceiptView */
export interface Receipt {
  id: number
  status: ReceiptStatus
  /** status = FAILED 일 때의 고정 코드 (NO_ITEMS, PARSE_FAILED, BUDGET_EXCEEDED 등) */
  failureReason: string | null
  storeName: string | null
  purchasedOn: string | null
  totalAmount: number | null
  itemsTotal: number
  /** 품목 금액 합과 합계가 5%보다 많이 다르면 true */
  totalMismatch: boolean
  items: ReceiptItem[]
  editedAt: string | null
  version: number
  /** 확정한 시각. 있으면 재고·지출에 반영된 영수증 */
  confirmedAt: string | null
  createdAt: string
}

export interface ReceiptItem {
  id: number
  rawName: string
  name: string
  category: ItemCategory
  quantity: number
  unit: QuantityUnit
  unitPrice: number | null
  amount: number
  /** true: 봉투·생활용품 등 재고에 넣지 않을 품목 */
  excluded: boolean
}

/** 확정할 때 담는 재료 (화면에서 고친 최종값). 구매일은 서버가 영수증 날짜로 정한다 */
export type ConfirmItem = Omit<NewItem, 'purchasedOn'>

/** POST /api/receipts/{id}/confirm: 확정한 영수증과 담은 재고. 다시 호출하면 같은 재고의 지금 상태 */
export interface ReceiptConfirmed {
  receipt: Receipt
  items: InventoryItem[]
}

/** 업로드·다시 시도 응답 (202) */
export interface ReceiptAccepted {
  id: number
  status: ReceiptStatus
}

/** GET /api/spending?month=: 확정한 영수증 기준 한 달 식비 (backend MonthlySpending) */
export interface MonthlySpending {
  /** 예: 2026-12 */
  month: string
  /** 영수증 합계의 합 (할인 반영) */
  total: number
  previousTotal: number
  /** 전월 대비 증감률(%). 전월 지출이 없으면 null */
  changePercent: number | null
  /** 품목 금액을 분류별로 더한 값, 큰 것부터. 할인 때문에 합이 total과 다를 수 있다 */
  categories: { category: ItemCategory; amount: number }[]
  receipts: { id: number; storeName: string | null; purchasedOn: string; amount: number }[]
}

/** GET /api/stats/monthly?months=: 오래된 달부터 이번 달까지 (backend MonthlyStats) */
export interface MonthlyStats {
  months: {
    /** 예: 2026-12 */
    month: string
    /** 확정한 영수증의 구매일 기준 식비 */
    spending: number
    receipts: number
    /** 먹었어요 건수 */
    consumed: number
    /** 버렸어요 건수 */
    discarded: number
    /** 그중 유통기한이 지나 버린 건수 */
    expiredDiscarded: number
    /** 버림 ÷ (먹음 + 버림), %. 둘 다 없으면 null */
    discardPercent: number | null
  }[]
}

export type AiFeature = 'RECEIPT' | 'CHAT' | 'RECOMMEND' | 'EMBED' | 'MENU' | 'RECIPE_GEN'

/** GET /api/ai-usage?month=: 우리 가구의 한 달 AI 사용량 (backend AiUsage). 비용은 달러, 로컬 모델은 0 */
export interface AiUsage {
  month: string
  calls: number
  failures: number
  costUsd: number
  /** 이번 달 서비스 전체 비용이 상한에 닿아 AI 기능이 폴백만 동작함 */
  budgetReached: boolean
  features: {
    feature: AiFeature
    calls: number
    failures: number
    costUsd: number
    inputTokens: number
    outputTokens: number
    avgLatencyMs: number | null
    /** 내가 오늘 쓴 횟수. 하루 제한은 사람마다 센다 */
    usedToday: number
    dailyLimit: number
  }[]
  models: { model: string; calls: number; failures: number; costUsd: number; avgLatencyMs: number | null }[]
}

/** RFC 9457 ProblemDetail + 고정 code (ADR 0007) */
export interface Problem {
  status: number
  title?: string
  detail?: string
  code?: string
  current?: InventoryItem
  /** DUPLICATE_RECEIPT: 이미 올린 영수증 id */
  receiptId?: number
}

/** GET /api/push/vapid-public-key */
export interface VapidPublicKey {
  publicKey: string
}

/** POST /api/push/test: 시험 알림을 받은 기기 수 */
export interface PushTestResult {
  sent: number
}

/** PUBLIC_DB 식약처 조리식품의 레시피 DB, GENERATED AI가 정리한 레시피, USER 직접 등록 */
export type RecipeSource = 'PUBLIC_DB' | 'GENERATED' | 'USER'

/** GET /api/recipes 의 한 줄. ingredientCount 중 ownedCount개가 냉장고에 있다 */
export interface RecipeSummary {
  id: number
  title: string
  category: string | null
  source: RecipeSource
  ingredientCount: number
  ownedCount: number
}

export interface RecipePage {
  items: RecipeSummary[]
  hasNext: boolean
}

/** 나누지 못한 줄은 name이 null이고 rawText만 보여 준다 */
export interface RecipeIngredient {
  section: string | null
  name: string | null
  amountText: string | null
  rawText: string
  owned: boolean
  /** 장보기 목록에 살 것으로 담겨 있는지 */
  inShoppingList: boolean
}

/** GET /api/recipes/{id} */
export interface RecipeDetail {
  id: number
  title: string
  category: string | null
  source: RecipeSource
  attribution: string | null
  ingredients: RecipeIngredient[]
  ingredientCount: number
  ownedCount: number
  steps: string[]
  /** AI가 정리한 레시피의 참고 링크. 없으면 빈 목록 */
  sourceUrls: string[]
  /** 우리 가구가 찜했는지 */
  saved: boolean
}

/** 메뉴 후보. 우리 레시피가 있으면 recipeId, 없으면 null (고르면 AI가 정리한다) */
export interface MenuCandidate {
  name: string
  recipeId: number | null
}

export interface SearchLink {
  title: string
  url: string
}

/** POST /api/menus/search. AI가 메뉴를 고르지 못하면 menus가 비고 links만 온다 */
export interface MenuSearchResult {
  question: string
  menus: MenuCandidate[]
  links: SearchLink[]
}

/** POST /api/menus/resolve. 레시피를 만들지 못하면 recipeId가 null이고 links만 온다 */
export interface MenuResolved {
  menuName: string
  recipeId: number | null
  generated: boolean
  links: SearchLink[]
}

export type ShoppingStatus = 'TODO' | 'BOUGHT'

/** 장보기 항목 */
export interface ShoppingItem {
  id: number
  name: string
  /** 화면에 보일 양 ("1/6개", "약간"). 없으면 null */
  amountText: string | null
  recipeId: number | null
  /** 레시피에서 담았으면 그 레시피 이름 */
  recipeTitle: string | null
  /** TODO 살 것, BOUGHT 산 것으로 체크함 (냉장고에 넣기 전) */
  status: ShoppingStatus
  version: number
}

/** GET /api/shopping-items */
export interface ShoppingList {
  toBuy: ShoppingItem[]
  /** 산 것으로 체크했고 아직 냉장고에 넣지 않은 것 (체크한 순) */
  bought: ShoppingItem[]
}

/** POST /api/shopping-items/store: 냉장고에 넣은 재고와 재고마다 이번에 늘어난 양 */
export interface StoredFromShopping {
  items: InventoryItem[]
  added: Record<number, number>
}

/** POST /api/recipes/{id}/cook */
export interface AddedFromRecipe {
  added: ShoppingItem[]
  /** 이미 살 것으로 담겨 있어 건너뛴 재료 수 */
  alreadyInList: number
}

/** GET /api/menus/status: 메뉴 찾기를 지금 쓸 수 있는지 */
export interface MenuStatus {
  available: boolean
  /** DAILY_LIMIT: 오늘 검색 한도를 다 씀, NOT_CONFIGURED: 검색 키 없음 */
  reason: 'DAILY_LIMIT' | 'NOT_CONFIGURED' | null
}

/** 냉장고 재료로 추천한 레시피 하나 */
export interface Recommendation {
  recipeId: number
  title: string
  /** 추천 이유 한 문장 */
  reason: string
  ingredientCount: number
  ownedCount: number
  /** 이 레시피가 쓰는 유통기한 임박 재료 */
  expiring: string[]
}

/** GET /api/recommendations */
export interface RecommendationResult {
  items: Recommendation[]
  /** 냉장고의 유통기한 임박 재료 */
  expiring: string[]
  /** AI: AI가 골라 이유를 씀, RULE: AI 없이 점수 순, EMPTY_FRIDGE: 냉장고가 빔 */
  source: 'AI' | 'RULE' | 'EMPTY_FRIDGE'
}

/** 대화에서 두부가 만든 제안. 버튼을 눌러야 반영된다 (POST /api/items/{itemId}/consume) */
export interface ChatAction {
  type: 'CONSUME'
  itemId: number
  version: number
  name: string
  amount: number
  unit: QuantityUnit
}

/** 대화 답에 붙는 우리 레시피. 누르면 레시피 화면 */
export interface ChatRecipe {
  recipeId: number
  title: string
  ingredientCount: number
  /** 냉장고에 있는 재료 수 */
  ownedCount: number
}

/** POST /api/chat */
export interface ChatAnswer {
  text: string
  actions: ChatAction[]
  recipes: ChatRecipe[]
  /** 요리를 물었는데 우리 레시피가 없을 때 메뉴 추천(네이버 검색)에 넘길 말. 누를 때만 검색한다 */
  menuQuery?: string | null
  /** AI: 도구로 확인해 답함, FALLBACK: 지금은 답할 수 없음 */
  source: 'AI' | 'FALLBACK'
}
