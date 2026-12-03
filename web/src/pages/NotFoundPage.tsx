import { Link } from 'react-router'

export function NotFoundPage() {
  return (
    <div className="mx-auto max-w-md py-16 text-center">
      <h1 className="text-lg font-semibold">Sayfa bulunamadı</h1>
      <Link to="/" className="mt-3 inline-block text-sm text-blue-700 hover:underline">
        Ana sayfaya dön
      </Link>
    </div>
  )
}
