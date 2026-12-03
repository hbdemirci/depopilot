import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/endpoints.ts'
import { FilterBar, type FilterField } from '../components/FilterBar.tsx'
import { EmptyState, ErrorMessage, Loading, PageHeader, Pagination, Table, Td, Th } from '../components/ui.tsx'
import { useUrlFilters } from '../lib/useUrlFilters.ts'

const KEYS = ['q', 'locationCode', 'aisle', 'category'] as const
type Key = (typeof KEYS)[number]

const FIELDS: readonly FilterField<Key>[] = [
  { key: 'q', label: 'Ürün (ad ya da SKU)', placeholder: 'hoparlör' },
  { key: 'locationCode', label: 'Raf kodu', placeholder: 'B-07-2' },
  { key: 'aisle', label: 'Koridor', placeholder: 'B' },
  {
    key: 'category',
    label: 'Kategori',
    type: 'select',
    options: [
      ['ELECTRONICS', 'Elektronik'],
      ['HOME_LIVING', 'Ev & Yaşam'],
      ['COSMETICS', 'Kozmetik'],
      ['STATIONERY', 'Kırtasiye'],
      ['SPORTS', 'Spor'],
    ],
  },
]

export function StockPage() {
  const { values, page, apply, setPage } = useUrlFilters(KEYS)
  const stock = useQuery({
    queryKey: ['stock', values, page],
    queryFn: () => api.stock({ ...values, page, size: 25 }),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader title="Stok" />
      <FilterBar fields={FIELDS} values={values} onApply={apply} />
      {stock.isPending && <Loading />}
      {stock.isError && <ErrorMessage error={stock.error} />}
      {stock.data && stock.data.items.length === 0 && <EmptyState>Filtreye uyan stok kaydı yok.</EmptyState>}
      {stock.data && stock.data.items.length > 0 && (
        <>
          <Table>
            <thead>
              <tr>
                <Th>Raf</Th>
                <Th>SKU</Th>
                <Th>Ürün</Th>
                <Th>Kategori</Th>
                <Th className="text-right">Adet</Th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {stock.data.items.map((entry) => (
                <tr key={entry.id} className="hover:bg-slate-50">
                  <Td className="font-mono font-medium">{entry.locationCode}</Td>
                  <Td className="font-mono text-xs">{entry.sku}</Td>
                  <Td>{entry.productName}</Td>
                  <Td>{entry.categoryLabel}</Td>
                  <Td className={`text-right font-medium ${entry.quantity === 0 ? 'text-red-700' : ''}`}>
                    {entry.quantity}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
          <Pagination
            page={stock.data.page}
            totalPages={stock.data.totalPages}
            totalItems={stock.data.totalItems}
            onPage={setPage}
          />
        </>
      )}
    </>
  )
}
