import { useState, type FormEvent } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { canOpen, homePath } from '../auth/roles.ts'
import { login, useSession } from '../auth/useSession.ts'
import { Button, ErrorMessage, inputClass } from '../components/ui.tsx'

export function LoginPage() {
  const session = useSession()
  const navigate = useNavigate()
  const location = useLocation()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)
  const from = (location.state as { from?: string } | null)?.from

  if (session) return <Navigate to={homePath(session.user.role)} replace />

  async function submit(event: FormEvent) {
    event.preventDefault()
    setPending(true)
    setError(null)
    try {
      const user = await login(username.trim(), password)
      // Oturum düşmeden önceki sayfaya yalnızca yeni rol açabiliyorsa dönülür (başka kullanıcı girmiş olabilir).
      navigate(from && canOpen(from, user.role) ? from : homePath(user.role), { replace: true })
    } catch (e) {
      setError(e)
      setPending(false)
    }
  }

  return (
    <div className="flex min-h-dvh items-center justify-center bg-slate-100 px-4">
      <form onSubmit={submit} className="w-full max-w-sm rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-semibold tracking-tight">
          Depo<span className="text-blue-600">Pilot</span>
        </h1>
        <p className="mt-1 text-sm text-slate-500">Bölge deposu operasyon platformu</p>
        <div className="mt-6 flex flex-col gap-4">
          <label className="flex flex-col gap-1 text-sm font-medium text-slate-700">
            Kullanıcı adı
            <input
              className={inputClass}
              autoComplete="username"
              autoFocus
              required
              value={username}
              onChange={(e) => setUsername(e.target.value)}
            />
          </label>
          <label className="flex flex-col gap-1 text-sm font-medium text-slate-700">
            Şifre
            <input
              className={inputClass}
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>
          {error !== null && <ErrorMessage error={error} />}
          <Button type="submit" disabled={pending} className="py-2">
            {pending ? 'Giriş yapılıyor…' : 'Giriş yap'}
          </Button>
        </div>
      </form>
    </div>
  )
}
