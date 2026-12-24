import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { api } from '../api/endpoints.ts'
import { navItemsFor, type NavItem } from '../auth/roles.ts'
import { logout, useCurrentUser } from '../auth/useSession.ts'

export function Layout() {
  const user = useCurrentUser()
  const items = navItemsFor(user.role)
  const location = useLocation()
  const [menuOpen, setMenuOpen] = useState(false)
  const pending = usePendingApprovals(user.role === 'MANAGER')
  // Sohbet ekranın tamamını kullanır; diğer sayfalar ortalanmış.
  const fullWidth = location.pathname === '/chat'

  const link = (item: NavItem) => (
    <NavLink
      key={item.path}
      to={item.path}
      onClick={() => setMenuOpen(false)}
      className={({ isActive }) =>
        `flex min-h-11 items-center justify-between rounded-lg px-3 pt-0.5 font-semibold ${item.secondary ? 'text-sm md:mt-auto' : ''} ${isActive ? 'bg-white text-sign' : 'text-white/85 hover:bg-white/10 hover:text-white'}`
      }
    >
      {item.label}
      {item.path === '/approvals' && pending > 0 && (
        <span className="grid h-6 min-w-6 place-items-center rounded-full bg-amber-400 px-1.5 pt-0.5 text-xs font-bold text-ink">
          {pending}
          <span className="sr-only"> bekleyen talep</span>
        </span>
      )}
    </NavLink>
  )

  return (
    <div className="flex min-h-dvh flex-col bg-white text-ink md:grid md:grid-cols-[14rem_minmax(0,1fr)]">
      <header className="z-[1100] bg-sign text-white md:sticky md:top-0 md:flex md:h-dvh md:flex-col md:p-4">
        <div className="flex items-center justify-between px-4 py-3 md:p-0 md:pt-1">
          <Logo />
          <button
            type="button"
            className="min-h-10 rounded-lg border border-white/50 px-3 pt-0.5 text-sm font-semibold md:hidden"
            aria-expanded={menuOpen}
            aria-controls="main-nav"
            onClick={() => setMenuOpen((open) => !open)}
          >
            Menü
          </button>
        </div>
        <div className={`${menuOpen ? 'block' : 'hidden'} px-4 pb-4 md:flex md:flex-1 md:flex-col md:p-0`}>
          <nav id="main-nav" aria-label="Ana menü" className="flex flex-col gap-1 md:mt-7 md:flex-1">
            {items.map(link)}
          </nav>
          <div className="mt-3 flex items-center justify-between gap-3 border-t border-white/25 pt-3 text-sm">
            <span className="min-w-0 pl-3 leading-snug">
              <span className="block truncate font-semibold">{user.fullName}</span>
              <span className="block truncate text-white/75">{user.roleLabel}</span>
            </span>
            <button
              type="button"
              onClick={logout}
              className="min-h-10 rounded-lg px-3 pt-0.5 font-semibold text-white/85 hover:bg-white/10 hover:text-white"
            >
              Çıkış
            </button>
          </div>
        </div>
      </header>
      <main
        className={
          fullWidth
            ? 'flex min-h-0 min-w-0 flex-1 flex-col md:h-dvh'
            : 'mx-auto w-full max-w-6xl min-w-0 flex-1 px-4 py-6 md:px-10 md:py-9'
        }
      >
        <Outlet />
      </main>
    </div>
  )
}

export function Logo({ large = false }: { large?: boolean }) {
  return (
    <span
      className={`inline-block rounded-lg border-2 border-white leading-none font-extrabold tracking-tight text-white ${large ? 'px-5 pt-3.5 pb-2.5 text-4xl' : 'px-3 pt-2 pb-1.5 text-xl'}`}
    >
      DepoPilot
    </span>
  )
}

/** Menüdeki sayı: müdürü bekleyen onay talepleri. */
function usePendingApprovals(enabled: boolean): number {
  const pending = useQuery({
    queryKey: ['approvals', 'pending-count'],
    queryFn: () => api.approvals({ status: 'PENDING', page: 0, size: 1 }),
    enabled,
    refetchInterval: 30_000,
  })
  return pending.data?.totalItems ?? 0
}
