import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { errorMessage } from '../lib/errors.ts'
import type { Tone } from '../lib/status.ts'

export function Loading({ label = 'Yükleniyor…' }: { label?: string }) {
  return (
    <p role="status" className="flex items-center gap-2 py-4 text-sm text-muted">
      <span className="size-4 animate-spin rounded-full border-2 border-line border-t-sign" />
      {label}
    </p>
  )
}

export function ErrorMessage({ error }: { error: unknown }) {
  return (
    <p role="alert" className="rounded-lg bg-red-50 px-3 py-2.5 text-sm text-red-800">
      {errorMessage(error)}
    </p>
  )
}

export function EmptyState({ children }: { children: ReactNode }) {
  return <p className="py-14 text-center text-muted">{children}</p>
}

const TONES: Record<Tone, string> = {
  neutral: 'bg-muted/60',
  blue: 'bg-blue-600',
  green: 'bg-emerald-600',
  amber: 'bg-amber-500',
  red: 'bg-red-600',
  violet: 'bg-violet-600',
}

/** Durum: renkli nokta ve metin (anlam yalnızca renkte değil). */
export function Badge({ tone = 'neutral', children }: { tone?: Tone; children: ReactNode }) {
  return (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
      <span aria-hidden className={`size-2 shrink-0 rounded-full ${TONES[tone]}`} />
      {children}
    </span>
  )
}

export function Plate({ children, className = '' }: { children: string; className?: string }) {
  return (
    <span className={`plate ${className}`}>
      <span>{children}</span>
    </span>
  )
}

type Variant = 'primary' | 'secondary' | 'danger'

const VARIANTS: Record<Variant, string> = {
  primary: 'bg-sign text-white hover:bg-sign-deep',
  secondary: 'border border-line bg-white text-ink hover:bg-sign-soft',
  danger: 'bg-red-700 text-white hover:bg-red-800',
}

export function Button({
  variant = 'primary',
  className = '',
  type = 'button',
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return (
    <button
      type={type}
      className={`inline-flex min-h-10 items-center justify-center gap-2 rounded-lg px-4 pt-0.5 text-sm font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${VARIANTS[variant]} ${className}`}
      {...props}
    />
  )
}

export function PageHeader({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="mb-6">
      <h1 className="text-3xl font-extrabold tracking-tight text-ink">{title}</h1>
      {children}
    </div>
  )
}

/** Birkaç seçenekten biri (sekme görünümünde). */
export function Segmented({
  label,
  options,
  value,
  onChange,
}: {
  label: string
  options: readonly (readonly [string, string])[]
  value: string
  onChange: (value: string) => void
}) {
  return (
    <div role="group" aria-label={label} className="flex flex-wrap gap-x-6 border-b border-line">
      {options.map(([key, text]) => (
        <button
          key={key}
          type="button"
          aria-pressed={key === value}
          onClick={() => onChange(key)}
          className={`-mb-px border-b-3 pt-2 pb-2 text-sm font-semibold ${key === value ? 'border-sign text-ink' : 'border-transparent text-muted hover:text-ink'}`}
        >
          {text}
        </button>
      ))}
    </div>
  )
}

/** Tek sayfalık listelerde görünmez. */
export function Pagination({
  page,
  totalPages,
  onPage,
}: {
  page: number
  totalPages: number
  onPage: (page: number) => void
}) {
  if (totalPages <= 1) return null
  return (
    <nav aria-label="Sayfalama" className="mt-5 flex items-center justify-center gap-4 text-sm text-muted">
      <Button variant="secondary" disabled={page <= 0} onClick={() => onPage(page - 1)}>
        Önceki
      </Button>
      <span>
        {page + 1} / {totalPages}
      </span>
      <Button variant="secondary" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>
        Sonraki
      </Button>
    </nav>
  )
}

export const inputClass =
  'min-h-10 w-full rounded-lg border border-line bg-white px-3 pt-0.5 text-base text-ink placeholder:text-muted/80 focus:border-sign focus:outline-none focus:ring-3 focus:ring-sign/15 md:text-sm'

export function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <label className="flex min-w-36 flex-1 flex-col gap-1 text-sm font-medium text-muted sm:flex-none">
      {label}
      {children}
    </label>
  )
}

export function Table({ children }: { children: ReactNode }) {
  return (
    <div className="overflow-x-auto">
      <table className="min-w-full text-sm">{children}</table>
    </div>
  )
}

export function Th({ children, className = '' }: { children?: ReactNode; className?: string }) {
  return (
    <th
      scope="col"
      className={`border-b border-line py-2 pr-4 text-left font-medium text-muted last:pr-0 ${className}`}
    >
      {children}
    </th>
  )
}

export function Td({ children, className = '' }: { children?: ReactNode; className?: string }) {
  return <td className={`border-b border-line py-3 pr-4 align-top text-ink last:pr-0 ${className}`}>{children}</td>
}
