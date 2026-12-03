import type { LoginResponse, UserInfo } from '../api/types.ts'

// Oturum: JWT ve kullanıcı bilgisi sessionStorage'da (sekme kapanınca silinir, ADR-009). Token yalnızca
// Authorization başlığında gönderilir; hiçbir yerde loglanmaz.

export interface Session {
  token: string
  expiresAt: string
  user: UserInfo
}

const STORAGE_KEY = 'depopilot.session'

type Listener = () => void
const listeners = new Set<Listener>()
let current: Session | null = read()

function read(): Session | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const session = JSON.parse(raw) as Session
    return isExpired(session) ? null : session
  } catch {
    return null
  }
}

function isExpired(session: Session): boolean {
  return Date.parse(session.expiresAt) <= Date.now()
}

function emit() {
  listeners.forEach((listener) => listener())
}

export const sessionStore = {
  get(): Session | null {
    if (current && isExpired(current)) {
      sessionStore.clear()
    }
    return current
  },

  token(): string | null {
    return sessionStore.get()?.token ?? null
  },

  set(login: LoginResponse) {
    current = { token: login.accessToken, expiresAt: login.expiresAt, user: login.user }
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(current))
    emit()
  },

  clear() {
    if (current === null) return
    current = null
    sessionStorage.removeItem(STORAGE_KEY)
    emit()
  },

  subscribe(listener: Listener): () => void {
    listeners.add(listener)
    return () => listeners.delete(listener)
  },

  /** Testler için: depodan yeniden oku. */
  reload() {
    current = read()
    emit()
  },
}
