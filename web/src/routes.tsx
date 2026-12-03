import type { ReactNode } from 'react'
import type { RouteObject } from 'react-router'
import { rolesFor } from './auth/roles.ts'
import { HomeRedirect, RequireAuth, RequireRole } from './components/guards.tsx'
import { Layout } from './components/Layout.tsx'
import { ApprovalsPage } from './pages/ApprovalsPage.tsx'
import { AuditPage } from './pages/AuditPage.tsx'
import { ChatPage } from './pages/ChatPage.tsx'
import { LoginPage } from './pages/LoginPage.tsx'
import { NotFoundPage } from './pages/NotFoundPage.tsx'
import { OrdersPage } from './pages/OrdersPage.tsx'
import { PickerPage } from './pages/PickerPage.tsx'
import { PlanDetailPage } from './pages/PlanDetailPage.tsx'
import { PlansPage } from './pages/PlansPage.tsx'
import { StockPage } from './pages/StockPage.tsx'

function guarded(path: string, element: ReactNode): RouteObject {
  const base = '/' + path.split('/')[0]
  return { path, element: <RequireRole roles={rolesFor(base)}>{element}</RequireRole> }
}

export const routes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
  {
    path: '/',
    element: (
      <RequireAuth>
        <Layout />
      </RequireAuth>
    ),
    children: [
      { index: true, element: <HomeRedirect /> },
      guarded('chat', <ChatPage />),
      guarded('approvals', <ApprovalsPage />),
      guarded('plans', <PlansPage />),
      guarded('plans/:id', <PlanDetailPage />),
      guarded('picker', <PickerPage />),
      guarded('orders', <OrdersPage />),
      guarded('stock', <StockPage />),
      guarded('audit', <AuditPage />),
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
