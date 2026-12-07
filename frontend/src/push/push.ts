import { api } from '../api/client'
import type { PushTestResult, VapidPublicKey } from '../api/types'
import { UserFacingError } from '../components/errors'

/**
 * 유통기한 알림(Web Push) 켜기·끄기. 알림은 서비스 워커(public/push-sw.js)가 받아 보여 준다.
 * - iOS는 홈 화면에 추가한 앱에서만 알림을 받을 수 있다 (Safari 탭에서는 PushManager가 없음)
 * - 구독 키는 서버의 VAPID 공개키로 만든다. 서버 키가 바뀌면 다시 구독한다
 */
export type PushSupport = 'supported' | 'needs-install' | 'unsupported'

export function pushSupport(): PushSupport {
  if ('serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window) return 'supported'
  const ios = /iPhone|iPad|iPod/.test(navigator.userAgent)
  return ios ? 'needs-install' : 'unsupported'
}

export class PushDeniedError extends UserFacingError {
  constructor() {
    super('알림이 차단돼 있어요. 브라우저 설정에서 이 사이트의 알림을 허용해 주세요.')
  }
}

async function registration() {
  return navigator.serviceWorker.ready
}

/** 이 브라우저의 구독. 권한이 없으면 구독이 남아 있어도 받을 수 없으므로 없는 것으로 본다 */
export async function currentSubscription(): Promise<PushSubscription | null> {
  if (Notification.permission !== 'granted') return null
  return (await registration()).pushManager.getSubscription()
}

/** 권한을 묻고 구독해 서버에 등록한다. 이미 구독돼 있으면 서버에 다시 알린다 (계정을 바꿔 로그인한 경우 등) */
export async function enablePush(): Promise<void> {
  const permission = await Notification.requestPermission()
  if (permission !== 'granted') throw new PushDeniedError()
  const { publicKey } = await api<VapidPublicKey>('GET', '/api/push/vapid-public-key')
  const key = base64UrlToBytes(publicKey)
  const { pushManager } = await registration()
  let subscription = await pushManager.getSubscription()
  if (subscription && !sameKey(subscription.options.applicationServerKey, key)) {
    await subscription.unsubscribe()
    subscription = null
  }
  subscription ??= await pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key })
  await syncSubscription(subscription)
}

/** 서버에 구독을 등록한다. 같은 주소면 지금 로그인한 사용자로 옮긴다 */
export async function syncSubscription(subscription: PushSubscription): Promise<void> {
  await api('POST', '/api/push/subscriptions', subscription.toJSON() as Record<string, unknown>)
}

export async function disablePush(): Promise<void> {
  const subscription = await (await registration()).pushManager.getSubscription()
  if (!subscription) return
  await api('DELETE', '/api/push/subscriptions', { endpoint: subscription.endpoint })
  await subscription.unsubscribe()
}

export async function sendTestPush(): Promise<number> {
  return (await api<PushTestResult>('POST', '/api/push/test')).sent
}

function base64UrlToBytes(value: string): Uint8Array<ArrayBuffer> {
  const base64 = (value + '='.repeat((4 - (value.length % 4)) % 4)).replace(/-/g, '+').replace(/_/g, '/')
  return Uint8Array.from(atob(base64), (c) => c.charCodeAt(0))
}

function sameKey(current: ArrayBuffer | null, expected: Uint8Array): boolean {
  if (!current) return false
  const bytes = new Uint8Array(current)
  return bytes.length === expected.length && bytes.every((b, i) => b === expected[i])
}
