import { ApiError } from '../api/client'

/** 서버 오류 code를 사용자 문구로 바꾼다. 모르는 code는 서버의 detail을 그대로 보여준다 */
const messages: Record<string, string> = {
  VERSION_CONFLICT: '다른 기기에서 먼저 바뀌었어요. 최신 상태로 다시 불러왔으니 확인 후 다시 시도해 주세요.',
  INSUFFICIENT_QUANTITY: '남은 양보다 많이 쓸 수 없어요.',
  ITEM_NOT_ACTIVE: '이미 다 먹었거나 버린 재고예요.',
  INVALID_INVITE_CODE: '초대 코드가 맞지 않아요.',
  INVITE_CODE_EXPIRED: '만료된 초대 코드예요. 새 코드를 받아 주세요.',
  ALREADY_IN_HOUSEHOLD: '이미 가구에 속해 있어요.',
  INVALID_LOGIN_CODE: '로그인 시간이 지났어요. 다시 로그인해 주세요.',
  IMAGE_TOO_LARGE: '사진이 너무 커요. 10MB 이하로 올려 주세요.',
  UNSUPPORTED_IMAGE_TYPE: 'JPG·PNG·WebP 사진만 올릴 수 있어요.',
  IMAGE_REQUIRED: '사진을 골라 주세요.',
  RECEIPT_UPLOAD_IN_PROGRESS: '같은 사진을 올리는 중이에요. 잠시 후 다시 시도해 주세요.',
  RECEIPT_NOT_RETRYABLE: '지금은 다시 읽을 수 없어요.',
  PUSH_NOT_SUBSCRIBED: '알림을 켠 기기가 없어요. 알림을 다시 켜 주세요.',
  INVALID_PUSH_SUBSCRIPTION: '이 브라우저의 알림 정보를 등록하지 못했어요.',
  BOUGHT_ITEM_USED: '이미 쓰거나 버린 재료라 되돌릴 수 없어요.',
  SHOPPING_ITEM_ALREADY_BOUGHT: '이미 산 것으로 표시했어요.',
  SHOPPING_ITEM_EXISTS: '이미 장보기 목록에 있어요.',
  MENU_SEARCH_DAILY_LIMIT: '오늘 메뉴 찾기 횟수를 다 썼어요. 내일 다시 이용해 주세요.',
  MENU_SEARCH_UNAVAILABLE: '지금은 메뉴를 찾을 수 없어요. 레시피 이름으로 찾아 주세요.',
}

/** 문구를 그대로 사용자에게 보여 줄 오류 (서버 오류가 아닌 브라우저 쪽 이유) */
export class UserFacingError extends Error {}

export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    return (error.code && messages[error.code]) ?? error.message
  }
  if (error instanceof UserFacingError) return error.message
  return '연결에 실패했어요. 잠시 후 다시 시도해 주세요.'
}
