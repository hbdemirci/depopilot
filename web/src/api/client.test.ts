import { describe, expect, it } from 'vitest'
import { sessionStore } from '../auth/session.ts'
import { signIn } from '../test/render.tsx'
import { mockApi } from '../test/http.ts'
import { ApiError, buildUrl, request } from './client.ts'

describe('api client', () => {
  it('drops empty query values', () => {
    expect(buildUrl('/api/orders', { status: 'NEW', city: '', page: 0, orderNo: undefined })).toBe(
      '/api/orders?status=NEW&page=0',
    )
  })

  it('sends the bearer token and returns JSON', async () => {
    signIn('MANAGER')
    const { calls } = mockApi({ 'GET /api/auth/me': { body: { username: 'manager' } } })
    await expect(request('/api/auth/me')).resolves.toEqual({ username: 'manager' })
    expect(calls[0].headers.Authorization).toBe('Bearer token-MANAGER')
  })

  it('uses the Turkish problem detail as the error message', async () => {
    signIn('DISPATCHER')
    mockApi({ 'GET /api/audit': { status: 403, body: { title: 'Yetkisiz', detail: 'Bu işlem için yetkiniz yok.' } } })
    const error = await request('/api/audit').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(403)
    expect((error as ApiError).message).toBe('Bu işlem için yetkiniz yok.')
    expect(sessionStore.get()).not.toBeNull()
  })

  it('ends the session on 401', async () => {
    signIn('MANAGER')
    mockApi({ 'GET /api/plans': { status: 401, body: { detail: 'Bu işlem için oturum açmanız gerekiyor.' } } })
    await expect(request('/api/plans')).rejects.toThrow('Bu işlem için oturum açmanız gerekiyor.')
    expect(sessionStore.get()).toBeNull()
  })
})
