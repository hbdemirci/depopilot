import { QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import type { Role, UserInfo } from '../api/types.ts'
import { sessionStore } from '../auth/session.ts'
import { queryClient } from '../queryClient.ts'
import { routes } from '../routes.tsx'

const ROLE_LABELS: Record<Role, string> = {
  MANAGER: 'Depo müdürü',
  DISPATCHER: 'Sevkiyat sorumlusu',
  PICKER: 'Toplayıcı',
  CUSTOMER: 'Müşteri',
}

export function testUser(role: Role, username = role.toLowerCase()): UserInfo {
  return { username, fullName: `Test ${ROLE_LABELS[role]}`, role, roleLabel: ROLE_LABELS[role], customerId: null }
}

export function signIn(role: Role) {
  sessionStore.set({
    accessToken: `token-${role}`,
    tokenType: 'Bearer',
    expiresIn: 3600,
    expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
    user: testUser(role),
  })
}

/** Uygulamayı verilen adreste, gerçek yönlendirme tablosuyla açar. */
export function renderApp(path: string, role?: Role) {
  if (role) signIn(role)
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  const result = render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
  return { ...result, router }
}
