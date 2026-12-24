import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { ShipmentView } from '../api/types.ts'
import { approval, geoJson, plan } from '../test/fixtures.ts'
import { mockApi } from '../test/http.ts'
import { renderApp } from '../test/render.tsx'

vi.mock('../components/LazyPlanMap.tsx', () => ({
  LazyPlanMap: ({ selected }: { selected: number | null }) => <div>Seçili rota: {selected ?? 'yok'}</div>,
}))

function shipment(id: number, plate: string, customers: string[]): ShipmentView {
  return {
    id,
    vehicle: { id, plate, type: 'VAN', typeLabel: 'Panelvan', maxWeightKg: 1200, maxVolumeM3: 10 },
    status: 'PLANNED',
    statusLabel: 'Planlandı',
    stopCount: customers.length,
    orderCount: customers.length,
    totalWeightKg: 600,
    totalVolumeM3: 8,
    weightUtilizationPct: 50,
    volumeUtilizationPct: 80,
    distanceKm: 142.6,
    stops: customers.map((customerName, i) => ({
      sequence: i + 1,
      customerId: id * 10 + i,
      customerName,
      district: 'Bornova',
      city: 'İzmir',
      lat: 38.4,
      lon: 27.2,
      orders: [{ id: i, orderNo: `SP-1${id}${i}` }],
    })),
  }
}

describe('plan ayrıntısı', () => {
  it('opens the stops of the chosen vehicle and highlights its route', async () => {
    mockApi({
      'GET /api/plans/12': {
        body: { ...plan, shipments: [shipment(1, '35 DP 101', ['Ali Ak']), shipment(2, '35 DP 102', ['Ece Su', 'Can Er'])] },
      },
      'GET /api/plans/12/geojson': { body: geoJson },
      'GET /api/approvals/7': { body: approval() },
    })
    renderApp('/plans/12', 'MANAGER')

    expect(await screen.findByRole('heading', { name: 'İzmir, Manisa' })).toBeInTheDocument()
    expect(await screen.findByText('Seçili rota: yok')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Onayla' })).toBeInTheDocument()
    expect(screen.queryByText('Ece Su')).toBeNull()

    // Doluluk, ağırlık ve hacmin büyüğüdür.
    const second = screen.getByRole('button', { name: /35 DP 102.*2 durak, 143 km.*%80 dolu/ })
    await userEvent.click(second)
    expect(screen.getByText('Seçili rota: 1')).toBeInTheDocument()
    const stops = within(screen.getByRole('list', { name: '35 DP 102 durakları' })).getAllByRole('listitem')
    expect(stops.map((li) => li.textContent)).toEqual(['1Ece SuBornova', '2Can ErBornova'])

    await userEvent.click(second)
    expect(screen.getByText('Seçili rota: yok')).toBeInTheDocument()
    expect(screen.queryByText('Ece Su')).toBeNull()
    expect(screen.getByText('1 sipariş plana alınamadı')).toBeInTheDocument()
  })
})
