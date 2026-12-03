import type { Attachment } from '../api/types.ts'

export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  text: string
  attachments: Attachment[]
  error?: boolean
}

export interface ChatHistory {
  conversationId: string | null
  messages: ChatMessage[]
}

// Sohbet geçmişi sekme boyunca (sessionStorage) ve kullanıcı başına tutulur; çıkışta silinir. Asistanın kendi
// belleği sunucu tarafındadır (kullanıcı:conversationId); burası yalnızca ekranda gösterilenler.
const PREFIX = 'depopilot.chat.'
const MAX_MESSAGES = 100

export function loadChatHistory(username: string): ChatHistory {
  try {
    const raw = sessionStorage.getItem(PREFIX + username)
    if (raw) return JSON.parse(raw) as ChatHistory
  } catch {
    // Bozuk kayıt: yeni sohbet.
  }
  return { conversationId: null, messages: [] }
}

export function saveChatHistory(username: string, history: ChatHistory) {
  const trimmed = { ...history, messages: history.messages.slice(-MAX_MESSAGES) }
  sessionStorage.setItem(PREFIX + username, JSON.stringify(trimmed))
}

export function clearChatHistory(username: string) {
  sessionStorage.removeItem(PREFIX + username)
}
