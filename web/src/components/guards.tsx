import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import type { Role } from '../api/types.ts'
import { homePath } from '../auth/roles.ts'
import { sessionStore } from '../auth/session.ts'
import { useSession } from '../auth/useSession.ts'

/**
 * Oturum yoksa giriş sayfasına; dönüşte istenen sayfaya geri gelinir. Kullanıcı Çıkış'a bastıysa dönüş adresi
 * taşınmaz: sonraki kullanıcı (ör. müdürden sonra toplayıcı) kendi ana sayfasına düşer.
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const session = useSession()
  const location = useLocation()
  if (!session) {
    const state = sessionStore.endedByUser() ? undefined : { from: location.pathname + location.search }
    return <Navigate to="/login" replace state={state} />
  }
  return children
}

/** Rolü sayfaya uygun değilse açıklama gösterir (menüde zaten görünmez). */
export function RequireRole({ roles, children }: { roles: readonly Role[]; children: ReactNode }) {
  const session = useSession()
  if (!session) return null
  if (!roles.includes(session.user.role)) {
    return (
      <div className="mx-auto max-w-md py-16 text-center">
        <h1 className="text-lg font-semibold">Bu sayfaya erişim yetkiniz yok</h1>
        <p className="mt-2 text-sm text-slate-600">{session.user.roleLabel} rolü bu sayfayı göremez.</p>
      </div>
    )
  }
  return children
}

export function HomeRedirect() {
  const session = useSession()
  return <Navigate to={session ? homePath(session.user.role) : '/login'} replace />
}
