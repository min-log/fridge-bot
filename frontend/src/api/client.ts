import type { Problem, TokenResponse } from './types'

/**
 * 액세스 토큰은 메모리에만 둔다 (ADR 0004). 새로고침하면 사라지므로 앱 시작 시
 * HttpOnly 쿠키의 리프레시 토큰으로 /api/auth/refresh 를 호출해 다시 받는다.
 */
let accessToken: string | null = null
let refreshing: Promise<boolean> | null = null
let onSessionExpired: () => void = () => {}

export class ApiError extends Error {
  readonly status: number
  readonly code?: string
  readonly problem: Problem

  constructor(problem: Problem) {
    super(problem.detail ?? problem.title ?? `요청 실패 (${problem.status})`)
    this.status = problem.status
    this.code = problem.code
    this.problem = problem
  }
}

export function setAccessToken(token: string | null) {
  accessToken = token
}

export function hasAccessToken() {
  return accessToken !== null
}

/** 리프레시까지 실패했을 때(로그아웃 상태) 호출할 함수. AuthProvider가 등록한다. */
export function setSessionExpiredHandler(handler: () => void) {
  onSessionExpired = handler
}

/**
 * 리프레시 토큰은 쓸 때마다 바뀐다(회전). 같은 토큰으로 두 번 요청하면 한쪽은 실패하므로,
 * 동시에 여러 요청이 401을 받아도 리프레시는 한 번만 보낸다.
 */
export function refreshAccessToken(): Promise<boolean> {
  refreshing ??= (async () => {
    try {
      const res = await fetch('/api/auth/refresh', { method: 'POST', credentials: 'same-origin' })
      if (!res.ok) {
        accessToken = null
        return false
      }
      accessToken = ((await res.json()) as TokenResponse).accessToken
      return true
    } finally {
      refreshing = null
    }
  })()
  return refreshing
}

export async function exchangeLoginCode(code: string): Promise<void> {
  const res = await fetch('/api/auth/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code }),
    credentials: 'same-origin',
  })
  if (!res.ok) throw await toApiError(res)
  accessToken = ((await res.json()) as TokenResponse).accessToken
}

export async function logout(): Promise<void> {
  try {
    await fetch('/api/auth/logout', { method: 'POST', credentials: 'same-origin' })
  } finally {
    accessToken = null
  }
}

/** JSON 본문, 또는 파일 업로드용 FormData (Content-Type은 브라우저가 경계값과 함께 넣는다) */
type Body = Record<string, unknown> | FormData | undefined

export async function api<T>(method: string, path: string, body?: Body): Promise<T> {
  let res = await send(method, path, body)
  if (res.status === 401 && (await refreshAccessToken())) {
    res = await send(method, path, body)
  }
  if (res.status === 401) {
    accessToken = null
    onSessionExpired()
  }
  if (!res.ok) throw await toApiError(res)
  if (res.status === 204) return undefined as T
  return (await res.json()) as T
}

/**
 * 화면을 떠나는 순간 보내는 요청. 탭을 닫거나 새로 고쳐도 끝까지 보내지도록 keepalive로 보내고, 결과는 보지 않는다
 */
export function sendOnLeave(method: string, path: string) {
  const headers: Record<string, string> = {}
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`
  fetch(path, { method, headers, keepalive: true }).catch(() => {})
}

function send(method: string, path: string, body: Body) {
  const headers: Record<string, string> = {}
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`
  if (body instanceof FormData) return fetch(path, { method, headers, body })
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  return fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
}

async function toApiError(res: Response): Promise<ApiError> {
  try {
    const problem = (await res.json()) as Problem
    return new ApiError({ ...problem, status: res.status })
  } catch {
    return new ApiError({ status: res.status })
  }
}
