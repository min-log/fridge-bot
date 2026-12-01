// 초대 링크로 들어온 코드를 로그인(OAuth 왕복) 동안 같은 탭에 보관한다.
// 비밀값이 아니고 7일이면 만료되는 코드라 sessionStorage에 둔다. 저장이 막힌 브라우저에서는 직접 입력하면 된다.
const KEY = 'pendingInviteCode'

export function savePendingInvite(code: string) {
  try {
    sessionStorage.setItem(KEY, code)
  } catch {
    // 저장할 수 없으면 무시한다
  }
}

export function getPendingInvite(): string | null {
  try {
    return sessionStorage.getItem(KEY)
  } catch {
    return null
  }
}

export function clearPendingInvite() {
  try {
    sessionStorage.removeItem(KEY)
  } catch {
    // 무시
  }
}
