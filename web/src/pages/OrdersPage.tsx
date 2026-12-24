import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/endpoints.ts'
import { FilterBar, type FilterField } from '../components/FilterBar.tsx'
import { Badge, EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { formatDay } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'
import { useUrlFilters } from '../lib/useUrlFilters.ts'

const KEYS = ['orderNo', 'status', 'dueDate', 'priority', 'city', 'district'] as const
type Key = (typeof KEYS)[number]

const FIELDS: readonly FilterField<Key>[] = [
  { key: 'orderNo', label: 'Sipariş no', placeholder: 'SP-10423' },
  {
    key: 'status',
    label: 'Durum',
    type: 'select',
    options: [
      ['NEW', 'Yeni'],
      ['PLANNED', 'Planlandı'],
      ['PICKING', 'Toplanıyor'],
      ['PICKED', 'Toplandı'],
      ['LOADED', 'Yüklendi'],
      ['IN_TRANSIT', 'Yolda'],
      ['DELIVERED', 'Teslim edildi'],
      ['CANCELLED', 'İptal edildi'],
    ],
  },
  { key: 'dueDate', label: 'Teslim tarihi', type: 'date' },
]

const MORE: readonly FilterField<Key>[] = [
  {
    key: 'priority',
    label: 'Öncelik',
    type: 'select',
    options: [
      ['NORMAL', 'Normal'],
      ['EXPRESS', 'Ekspres'],
    ],
  },
  { key: 'city', label: 'Şehir', placeholder: 'İzmir' },
  { key: 'district', label: 'İlçe', placeholder: 'Bornova' },
]

export function OrdersPage() {
  const { values, page, apply, setPage } = useUrlFilters(KEYS)
  const orders = useQuery({
    queryKey: ['orders', values, page],
    queryFn: () => api.orders({ ...values, page, size: 25 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Siparişler" />
      <FilterBar fields={FIELDS} more={MORE} values={values} onApply={apply} />
      {orders.isPending && <Loading />}
      {orders.isError && <ErrorMessage error={orders.error} />}
      {orders.data && orders.data.items.length === 0 && <EmptyState>Filtreye uyan sipariş yok.</EmptyState>}
      {orders.data && orders.data.items.length > 0 && (
        <>
          <Table>
            <thead>
              <tr>
                <Th>Sipariş</Th>
                <Th>Müşteri</Th>
                <Th>Durum</Th>
                <Th>Teslim</Th>
              </tr>
            </thead>
            <tbody>
              {orders.data.items.map((order) => (
                <tr key={order.id}>
                  <Td className="whitespace-nowrap">
                    <span className="font-bold">{order.orderNo}</span>
                    {order.priority === 'EXPRESS' && (
                      <span className="block font-semibold text-violet-700">{order.priorityLabel}</span>
                    )}
                  </Td>
                  <Td>
                    {order.customerName}
                    <span className="block text-muted">
                      {order.district}, {order.city}
                    </span>
                  </Td>
                  <Td>
                    <Badge tone={statusTone(order.status)}>{order.statusLabel}</Badge>
                  </Td>
                  <Td className="whitespace-nowrap">{formatDay(order.dueDate)}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={orders.data.page}
            totalPages={orders.data.totalPages}
            onPage={setPage}
          />
        </>
      )}
    </>
  )
}
