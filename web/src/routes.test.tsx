import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { mockApi } from './test/http.ts'
import { renderApp, testUser } from './test/render.tsx'

describe('giriş ve yönlendirme', () => {
  it('redirects to login without a session and logs in to the role home page', async () => {
    const { calls } = mockApi({
      'POST /api/auth/login': {
        body: {
          accessToken: 'jwt',
          tokenType: 'Bearer',
          expiresIn: 3600,
          expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
          user: testUser('PICKER', 'toplayici1'),
        },
      },
      'GET /api/picking/my-tasks': { body: { lists: [], tasks: [], totalTodo: 0 } },
    })
    const { router } = renderApp('/stock')
    expect(router.state.location.pathname).toBe('/login')

    await userEvent.type(screen.getByLabelText('Kullanıcı adı'), 'toplayici1')
    await userEvent.type(screen.getByLabelText('Şifre'), 'sifre')
    await userEvent.click(screen.getByRole('button', { name: 'Giriş yap' }))

    expect(calls[0].body).toEqual({ username: 'toplayici1', password: 'sifre' })
    // Giriş öncesi istenen sayfaya dönülür.
    expect(await screen.findByRole('heading', { name: 'Stok' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/stock')
  })

  it('sends a newly logged-in user home when the previous page is not allowed for the role', async () => {
    mockApi({
      'POST /api/auth/login': {
        body: {
          accessToken: 'jwt',
          tokenType: 'Bearer',
          expiresIn: 3600,
          expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
          user: testUser('CUSTOMER', 'musteri1'),
        },
      },
    })
    const { router } = renderApp('/picker')
    await userEvent.type(screen.getByLabelText('Kullanıcı adı'), 'musteri1')
    await userEvent.type(screen.getByLabelText('Şifre'), 'sifre')
    await userEvent.click(screen.getByRole('button', { name: 'Giriş yap' }))
    expect(await screen.findByRole('region', { name: 'Sohbet' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/chat')
  })

  it('sends the next user to their own home page after an explicit logout', async () => {
    mockApi({
      'POST /api/auth/login': {
        body: {
          accessToken: 'jwt',
          tokenType: 'Bearer',
          expiresIn: 3600,
          expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
          user: testUser('PICKER', 'toplayici1'),
        },
      },
      'GET /api/picking/my-tasks': { body: { lists: [], tasks: [], totalTodo: 0 } },
    })
    // Müdür sohbetteyken çıkar; toplayıcı da sohbeti açabilir ama kendi görev ekranına düşmeli.
    const { router } = renderApp('/chat', 'MANAGER')
    await userEvent.click(screen.getAllByRole('button', { name: 'Çıkış' })[0])
    expect(router.state.location.pathname).toBe('/login')

    await userEvent.type(screen.getByLabelText('Kullanıcı adı'), 'toplayici1')
    await userEvent.type(screen.getByLabelText('Şifre'), 'sifre')
    await userEvent.click(screen.getByRole('button', { name: 'Giriş yap' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/picker'))
  })

  it('shows the server message when login fails', async () => {
    mockApi({ 'POST /api/auth/login': { status: 401, body: { detail: 'Kullanıcı adı veya şifre hatalı.' } } })
    renderApp('/login')
    await userEvent.type(screen.getByLabelText('Kullanıcı adı'), 'mudur')
    await userEvent.type(screen.getByLabelText('Şifre'), 'yanlis')
    await userEvent.click(screen.getByRole('button', { name: 'Giriş yap' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Kullanıcı adı veya şifre hatalı.')
  })

  it('shows menu items by role', () => {
    mockApi({})
    renderApp('/plans', 'MANAGER')
    const managerMenu = within(screen.getByRole('navigation', { name: 'Ana menü' }))
    expect(managerMenu.getAllByRole('link').map((a) => a.textContent)).toEqual([
      'Sohbet',
      'Onaylar',
      'Planlar',
      'Siparişler',
      'Stok',
      'Denetim kaydı',
    ])
  })

  it('hides manager pages from the dispatcher', () => {
    mockApi({})
    renderApp('/audit', 'DISPATCHER')
    const menu = within(screen.getByRole('navigation', { name: 'Ana menü' }))
    expect(menu.queryByRole('link', { name: 'Onaylar' })).toBeNull()
    expect(menu.queryByRole('link', { name: 'Denetim kaydı' })).toBeNull()
    expect(screen.getByRole('heading', { name: 'Bu sayfaya erişim yetkiniz yok' })).toBeInTheDocument()
  })

  it('sends pickers to their task screen and customers to chat', () => {
    mockApi({ 'GET /api/picking/my-tasks': { body: { lists: [], tasks: [], totalTodo: 0 } } })
    const picker = renderApp('/', 'PICKER')
    expect(picker.router.state.location.pathname).toBe('/picker')
    picker.unmount()
    const customer = renderApp('/', 'CUSTOMER')
    expect(customer.router.state.location.pathname).toBe('/chat')
  })
})
