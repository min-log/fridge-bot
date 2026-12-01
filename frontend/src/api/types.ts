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

/** RFC 9457 ProblemDetail + 고정 code (ADR 0007) */
export interface Problem {
  status: number
  title?: string
  detail?: string
  code?: string
  current?: InventoryItem
}
