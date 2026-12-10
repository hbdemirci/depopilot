import { useSyncExternalStore } from 'react'
import { api } from '../api/endpoints.ts'
import { queryClient } from '../queryClient.ts'
import { clearChatHistory } from '../chat/chatStorage.ts'
import { sessionStore, type Session } from './session.ts'

export function useSession(): Session | null {
  return useSyncExternalStore(sessionStore.subscribe, sessionStore.get, sessionStore.get)
}

/** Oturum açık sayfalarda kullanılır (RequireAuth altında). */
export function useCurrentUser() {
  const session = useSession()
  if (!session) throw new Error('Oturum yok')
  return session.user
}

export async function login(username: string, password: string) {
  const response = await api.login(username, password)
  queryClient.clear()
  sessionStore.set(response)
  return response.user
}

export function logout() {
  const username = sessionStore.get()?.user.username
  if (username) clearChatHistory(username)
  sessionStore.clear(true)
  queryClient.clear()
}
