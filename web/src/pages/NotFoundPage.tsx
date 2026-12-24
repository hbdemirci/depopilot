import { Link } from 'react-router'

export function NotFoundPage() {
  return (
    <div className="mx-auto max-w-md py-16 text-center">
      <h1 className="text-2xl font-extrabold">Sayfa bulunamadı</h1>
      <Link to="/" className="mt-3 inline-block font-semibold text-sign underline underline-offset-3">
        Ana sayfaya dön
      </Link>
    </div>
  )
}
