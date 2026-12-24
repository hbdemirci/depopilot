import { useState, type FormEvent } from 'react'
import { Button, Field, inputClass } from './ui.tsx'

export interface FilterField<K extends string> {
  key: K
  label: string
  type?: 'text' | 'select' | 'date'
  placeholder?: string
  options?: readonly (readonly [string, string])[]
}

/**
 * Filtre formu: seçimler hemen, metin alanları "Ara" ya da Enter ile uygulanır. `more` alanları
 * "Daha fazla filtre" açılınca (ya da biri doluysa) görünür.
 */
export function FilterBar<K extends string>({
  fields,
  more = [],
  values,
  onApply,
}: {
  fields: readonly FilterField<K>[]
  more?: readonly FilterField<K>[]
  values: Record<K, string>
  onApply: (values: Record<K, string>) => void
}) {
  const [draft, setDraft] = useState(values)
  const [applied, setApplied] = useState(values)
  const [open, setOpen] = useState(() => more.some((field) => values[field.key] !== ''))
  // Adres çubuğu dışarıdan değişirse (geri tuşu, bağlantı) taslak da güncellenir.
  if (JSON.stringify(applied) !== JSON.stringify(values)) {
    setApplied(values)
    setDraft(values)
  }
  const filtered = Object.values(values).some((value) => value !== '')

  const set = (key: K, value: string, applyNow: boolean) => {
    const next = { ...draft, [key]: value }
    setDraft(next)
    if (applyNow) onApply(next)
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    onApply(draft)
  }

  function clear() {
    const empty = Object.fromEntries([...fields, ...more].map((f) => [f.key, ''])) as Record<K, string>
    setDraft(empty)
    onApply(empty)
  }

  const control = (field: FilterField<K>) => (
    <Field key={field.key} label={field.label}>
      {field.type === 'select' ? (
        <select className={inputClass} value={draft[field.key]} onChange={(e) => set(field.key, e.target.value, true)}>
          <option value="">Tümü</option>
          {field.options?.map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      ) : (
        <input
          className={inputClass}
          type={field.type === 'date' ? 'date' : 'search'}
          placeholder={field.placeholder}
          value={draft[field.key]}
          onChange={(e) => set(field.key, e.target.value, field.type === 'date')}
        />
      )}
    </Field>
  )

  return (
    <form onSubmit={submit} className="mb-5 flex flex-col gap-3" aria-label="Filtreler">
      <div className="flex flex-wrap items-end gap-3">
        {fields.map(control)}
        <Button type="submit">Ara</Button>
        {more.length > 0 && (
          <button
            type="button"
            aria-expanded={open}
            onClick={() => setOpen((shown) => !shown)}
            className="min-h-10 px-1 pt-0.5 text-sm font-semibold text-sign underline underline-offset-3"
          >
            {open ? 'Daha az filtre' : 'Daha fazla filtre'}
          </button>
        )}
        {filtered && (
          <button
            type="button"
            onClick={clear}
            className="min-h-10 px-1 pt-0.5 text-sm font-semibold text-sign underline underline-offset-3"
          >
            Temizle
          </button>
        )}
      </div>
      {open && more.length > 0 && <div className="flex flex-wrap items-end gap-3">{more.map(control)}</div>}
    </form>
  )
}
