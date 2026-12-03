import { useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { navItemsFor } from '../auth/roles.ts'
import { logout, useCurrentUser } from '../auth/useSession.ts'

export function Layout() {
  const user = useCurrentUser()
  const items = navItemsFor(user.role)
  const location = useLocation()
  const [menuOpen, setMenuOpen] = useState(false)
  // Sohbet ve harita ekranın tamamını kullanır; diğer sayfalar ortalanmış.
  const fullWidth = location.pathname === '/chat'

  return (
    <div className={`flex min-h-dvh flex-col bg-slate-50 text-slate-900 ${fullWidth ? 'lg:h-dvh' : ''}`}>
      <header className="border-b border-slate-200 bg-white">
        <div className="flex items-center gap-4 px-4 py-2.5">
          <span className="text-lg font-semibold tracking-tight">
            Depo<span className="text-blue-600">Pilot</span>
          </span>
          <button
            type="button"
            className="ml-auto rounded-md border border-slate-300 px-2 py-1 text-sm md:hidden"
            aria-expanded={menuOpen}
            aria-controls="main-nav"
            onClick={() => setMenuOpen((open) => !open)}
          >
            Menü
          </button>
          <nav
            id="main-nav"
            aria-label="Ana menü"
            className={`${menuOpen ? 'flex' : 'hidden'} absolute inset-x-0 top-12 z-[1100] flex-col gap-1 border-b border-slate-200 bg-white p-3 md:static md:z-auto md:flex md:flex-row md:border-0 md:p-0`}
          >
            {items.map((item) => (
              <NavLink
                key={item.path}
                to={item.path}
                onClick={() => setMenuOpen(false)}
                className={({ isActive }) =>
                  `rounded-md px-3 py-1.5 text-sm font-medium ${isActive ? 'bg-slate-900 text-white' : 'text-slate-600 hover:bg-slate-100'}`
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="hidden items-center gap-3 md:ml-auto md:flex">
            <span className="text-right text-sm leading-tight">
              <span className="block font-medium">{user.fullName}</span>
              <span className="block text-xs text-slate-500">{user.roleLabel}</span>
            </span>
            <button
              type="button"
              onClick={logout}
              className="rounded-md border border-slate-300 px-2.5 py-1 text-sm hover:bg-slate-50"
            >
              Çıkış
            </button>
          </div>
        </div>
        {menuOpen && (
          <div className="flex items-center justify-between border-t border-slate-100 px-4 py-2 text-sm md:hidden">
            <span>
              {user.fullName} · <span className="text-slate-500">{user.roleLabel}</span>
            </span>
            <button type="button" onClick={logout} className="rounded-md border border-slate-300 px-2.5 py-1">
              Çıkış
            </button>
          </div>
        )}
      </header>
      <main className={fullWidth ? 'flex min-h-0 flex-1 flex-col' : 'mx-auto w-full max-w-7xl flex-1 px-4 py-5'}>
        <Outlet />
      </main>
    </div>
  )
}
