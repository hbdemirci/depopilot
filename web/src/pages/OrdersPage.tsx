import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/endpoints.ts'
import { FilterBar, type FilterField } from '../components/FilterBar.tsx'
import { Badge, EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { formatDate } from '../lib/format.ts'
import { statusTone } from '../lib/status.ts'
import { useUrlFilters } from '../lib/useUrlFilters.ts'

const KEYS = ['orderNo', 'status', 'priority', 'city', 'district', 'dueDate'] as const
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
  { key: 'dueDate', label: 'Teslim tarihi', type: 'date' },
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
      <FilterBar fields={FIELDS} values={values} onApply={apply} />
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
                <Th>Konum</Th>
                <Th>Durum</Th>
                <Th>Öncelik</Th>
                <Th>Teslim</Th>
                <Th>Oluşturma</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {orders.data.items.map((order) => (
                <tr key={order.id} className="hover:bg-slate-50">
                  <Td className="font-medium">{order.orderNo}</Td>
                  <Td>{order.customerName}</Td>
                  <Td>
                    {order.district} / {order.city}
                  </Td>
                  <Td>
                    <Badge tone={statusTone(order.status)}>{order.statusLabel}</Badge>
                  </Td>
                  <Td>
                    {order.priority === 'EXPRESS' ? <Badge tone="violet">{order.priorityLabel}</Badge> : order.priorityLabel}
                  </Td>
                  <Td>{formatDate(order.dueDate)}</Td>
                  <Td className="text-slate-500">{formatDate(order.createdAt)}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={orders.data.page}
            totalPages={orders.data.totalPages}
            totalItems={orders.data.totalItems}
            onPage={setPage}
          />
        </>
      )}
    </>
  )
}
