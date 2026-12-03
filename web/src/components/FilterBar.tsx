import { useState, type FormEvent } from 'react'
import { Button, Field, inputClass } from './ui.tsx'

export interface FilterField<K extends string> {
  key: K
  label: string
  type?: 'text' | 'select' | 'date'
  placeholder?: string
  options?: readonly (readonly [string, string])[]
}

/** Filtre formu: seçimler hemen, metin alanları "Filtrele" ya da Enter ile uygulanır. */
export function FilterBar<K extends string>({
  fields,
  values,
  onApply,
}: {
  fields: readonly FilterField<K>[]
  values: Record<K, string>
  onApply: (values: Record<K, string>) => void
}) {
  const [draft, setDraft] = useState(values)
  const [applied, setApplied] = useState(values)
  // Adres çubuğu dışarıdan değişirse (geri tuşu, bağlantı) taslak da güncellenir.
  if (JSON.stringify(applied) !== JSON.stringify(values)) {
    setApplied(values)
    setDraft(values)
  }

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
    const empty = Object.fromEntries(fields.map((f) => [f.key, ''])) as Record<K, string>
    setDraft(empty)
    onApply(empty)
  }

  return (
    <form onSubmit={submit} className="mb-4 flex flex-wrap items-end gap-3" aria-label="Filtreler">
      {fields.map((field) => (
        <Field key={field.key} label={field.label}>
          {field.type === 'select' ? (
            <select
              className={inputClass}
              value={draft[field.key]}
              onChange={(e) => set(field.key, e.target.value, true)}
            >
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
      ))}
      <Button type="submit">Filtrele</Button>
      <Button variant="secondary" onClick={clear}>
        Temizle
      </Button>
    </form>
  )
}
