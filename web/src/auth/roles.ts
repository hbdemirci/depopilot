import type { Role } from '../api/types.ts'

export const STAFF: readonly Role[] = ['MANAGER', 'DISPATCHER']
export const ALL_ROLES: readonly Role[] = ['MANAGER', 'DISPATCHER', 'PICKER', 'CUSTOMER']

export interface NavItem {
  path: string
  label: string
  roles: readonly Role[]
  /** Günlük işte gerekmeyen sayfa: menünün altında, ayrı durur. */
  secondary?: boolean
}

// Menü ve sayfa erişimi aynı tablodan. Yetki kararı yine de sunucudadır (SecurityConfig, MCP AccessGuard);
// burası yalnızca kullanıcının işine yaramayacak sayfaları gizler.
export const NAV_ITEMS: readonly NavItem[] = [
  { path: '/chat', label: 'Sohbet', roles: ALL_ROLES },
  { path: '/picker', label: 'Görevlerim', roles: ['PICKER'] },
  { path: '/approvals', label: 'Onaylar', roles: ['MANAGER'] },
  { path: '/plans', label: 'Planlar', roles: STAFF },
  { path: '/orders', label: 'Siparişler', roles: STAFF },
  { path: '/stock', label: 'Stok', roles: ['MANAGER', 'DISPATCHER', 'PICKER'] },
  { path: '/audit', label: 'Denetim kaydı', roles: ['MANAGER'], secondary: true },
]

export function navItemsFor(role: Role): NavItem[] {
  return NAV_ITEMS.filter((item) => item.roles.includes(role))
}

export function rolesFor(path: string): readonly Role[] {
  return NAV_ITEMS.find((item) => item.path === path)?.roles ?? []
}

/** Rol bu adresi açabilir mi? ("/plans/12?x=1" → "/plans" kuralı.) */
export function canOpen(path: string, role: Role): boolean {
  const base = '/' + (path.split(/[?#]/)[0].split('/')[1] ?? '')
  return rolesFor(base).includes(role)
}

/** Girişten sonra açılan sayfa: toplayıcı görev ekranına, diğerleri sohbete. */
export function homePath(role: Role): string {
  return role === 'PICKER' ? '/picker' : '/chat'
}

export function isStaff(role: Role): boolean {
  return STAFF.includes(role)
}
