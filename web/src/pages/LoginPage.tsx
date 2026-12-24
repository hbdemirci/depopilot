import { useState, type FormEvent } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { canOpen, homePath } from '../auth/roles.ts'
import { login, useSession } from '../auth/useSession.ts'
import { Logo } from '../components/Layout.tsx'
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
    <div className="flex min-h-dvh flex-col items-center justify-center bg-sign px-4 py-10">
      <Logo large />
      <form onSubmit={submit} className="mt-8 w-full max-w-sm rounded-2xl bg-white p-7 text-ink">
        <h1 className="text-2xl font-extrabold tracking-tight">Giriş</h1>
        <div className="mt-5 flex flex-col gap-4">
          <label className="flex flex-col gap-1 text-sm font-medium text-muted">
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
          <label className="flex flex-col gap-1 text-sm font-medium text-muted">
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
          <Button type="submit" disabled={pending} className="mt-1 min-h-11 text-base">
            {pending ? 'Giriş yapılıyor…' : 'Giriş yap'}
          </Button>
        </div>
      </form>
    </div>
  )
}
