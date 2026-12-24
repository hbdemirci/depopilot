import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { approval, geoJson, plan } from '../test/fixtures.ts'
import { mockApi } from '../test/http.ts'
import { renderApp } from '../test/render.tsx'

// Leaflet jsdom'da ölçü alamaz; harita bileşeni yerine aldığı veriyi gösteren bir yer tutucu.
vi.mock('../components/LazyPlanMap.tsx', () => ({
  LazyPlanMap: ({ geoJson }: { geoJson: { planId: number } }) => <div>Harita: plan {geoJson.planId}</div>,
}))

const planReply = {
  conversationId: 'c1',
  reply: 'Plan #12 hazır; müdür onayı bekliyor.',
  attachments: [
    { type: 'SHIPMENT_PLAN', id: 12 },
    { type: 'PENDING_ACTION', id: 7 },
    { type: 'ORDER', id: 5, key: 'SP-10423' },
  ],
}

describe('sohbet ekranı', () => {
  it('sends the message and shows plan metrics, the map and approval buttons for the manager', async () => {
    const { calls } = mockApi({
      'POST /api/chat': { body: planReply },
      'GET /api/plans/12': { body: plan },
      'GET /api/plans/12/geojson': { body: geoJson },
      'GET /api/approvals/7': { body: approval() },
      'POST /api/approvals/7/approve': {
        body: approval({ status: 'APPROVED', statusLabel: 'Onaylandı', decidedBy: 'mudur', decisionNote: 'Plan #12 onaylandı.' }),
      },
    })
    renderApp('/chat', 'MANAGER')

    await userEvent.type(screen.getByLabelText('Mesaj'), 'Yarın İzmir ve Manisa siparişlerini planla{Enter}')
    expect(await screen.findByText('Plan #12 hazır; müdür onayı bekliyor.')).toBeInTheDocument()
    expect(calls.find((c) => c.path === '/api/chat')?.body).toEqual({
      message: 'Yarın İzmir ve Manisa siparişlerini planla',
    })

    const metrics = await screen.findByLabelText('Plan metrikleri')
    expect(metrics).toHaveTextContent('4 araç')
    expect(metrics).toHaveTextContent('512 km')
    expect(metrics).toHaveTextContent('Basit plana göre 1 araç daha az ve %18,2 daha az km.')
    expect(await screen.findByText('Harita: plan 12')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'SP-10423' })).toHaveAttribute('href', '/orders?orderNo=SP-10423')

    const card = await screen.findByRole('article', { name: 'Onay talebi #7' })
    await userEvent.click(within(card).getByRole('button', { name: 'Onayla' }))
    expect(await within(card).findByText(/Plan #12 onaylandı/)).toBeInTheDocument()
    expect(within(card).queryByRole('button', { name: 'Onayla' })).toBeNull()
    expect(calls.some((c) => c.method === 'POST' && c.path === '/api/approvals/7/approve')).toBe(true)

    // Plan ve onayı tek karttadır; aynı talep ikinci kez gösterilmez.
    expect(screen.getAllByRole('article', { name: 'Onay talebi #7' })).toHaveLength(1)

    // Harita kapatılıp plan kartından yeniden açılabilir.
    await userEvent.click(screen.getByRole('button', { name: 'Haritayı kapat' }))
    expect(screen.queryByRole('region', { name: 'Harita' })).toBeNull()
    await userEvent.click(screen.getByRole('button', { name: 'Haritada göster' }))
    expect(await screen.findByText('Harita: plan 12')).toBeInTheDocument()

    // İkinci mesaj aynı konuşmada gider.
    await userEvent.type(screen.getByLabelText('Mesaj'), 'Teşekkürler{Enter}')
    await screen.findAllByText('Plan #12 hazır; müdür onayı bekliyor.')
    expect(calls.filter((c) => c.path === '/api/chat')[1].body).toEqual({ conversationId: 'c1', message: 'Teşekkürler' })
  })

  it('shows the pending state without buttons to the dispatcher', async () => {
    const { calls } = mockApi({
      'POST /api/chat': { body: planReply },
      'GET /api/plans/12': { body: plan },
      'GET /api/plans/12/geojson': { body: geoJson },
    })
    renderApp('/chat', 'DISPATCHER')
    await userEvent.click(screen.getByRole('button', { name: 'Yarın teslim edilecek İzmir ve Manisa siparişlerini planla' }))
    expect(await screen.findByText(/Talep #7 müdür onayı bekliyor/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Onayla' })).toBeNull()
    expect(calls.some((c) => c.path.startsWith('/api/approvals'))).toBe(false)
  })

  it('shows chat errors and has no map for customers', async () => {
    mockApi({ 'POST /api/chat': { status: 503, body: { detail: 'Sohbet asistanı yapılandırılmamış.' } } })
    renderApp('/chat', 'CUSTOMER')
    expect(screen.queryByRole('region', { name: 'Harita' })).toBeNull()
    await userEvent.click(screen.getByRole('button', { name: 'SP-10423 nerede?' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Sohbet asistanı yapılandırılmamış.')
  })
})
