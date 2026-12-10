import { useMutation, useQuery } from '@tanstack/react-query'
import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { api } from '../api/endpoints.ts'
import type { Attachment, Role } from '../api/types.ts'
import { isStaff } from '../auth/roles.ts'
import { useCurrentUser } from '../auth/useSession.ts'
import { AttachmentCards } from '../chat/AttachmentCards.tsx'
import { loadChatHistory, saveChatHistory, type ChatHistory, type ChatMessage } from '../chat/chatStorage.ts'
import { LazyPlanMap } from '../components/LazyPlanMap.tsx'
import { RichText } from '../components/RichText.tsx'
import { Button, ErrorMessage, Loading } from '../components/ui.tsx'
import { errorMessage } from '../lib/errors.ts'

const MAX_MESSAGE = 2000

const SUGGESTIONS: Record<Role, string[]> = {
  MANAGER: [
    'Günün özetini ver',
    'Yarın teslim edilecek İzmir ve Manisa siparişlerini planla',
    'Stoğu azalan ürünler hangileri?',
  ],
  DISPATCHER: [
    'Günün özetini ver',
    'Yarın teslim edilecek İzmir ve Manisa siparişlerini planla',
    'Müsait araçları listele',
  ],
  PICKER: ['Sıradaki görevim ne?', 'Bluetooth hoparlör hangi rafta?'],
  CUSTOMER: ['SP-10423 nerede?', 'Siparişimi iptal etmek istiyorum'],
}

function latestPlanId(messages: ChatMessage[]): number | null {
  for (let i = messages.length - 1; i >= 0; i--) {
    const plan = messages[i].attachments.find((a: Attachment) => a.type === 'SHIPMENT_PLAN')
    if (plan) return plan.id
  }
  return null
}

let nextId = 0
const messageId = () => `${Date.now()}-${nextId++}`

export function ChatPage() {
  const user = useCurrentUser()
  const [history, setHistory] = useState<ChatHistory>(() => loadChatHistory(user.username))
  const [input, setInput] = useState('')
  const [selectedPlanId, setSelectedPlanId] = useState<number | null>(() => latestPlanId(history.messages))
  const endRef = useRef<HTMLDivElement>(null)
  const showMap = isStaff(user.role)

  useEffect(() => {
    saveChatHistory(user.username, history)
  }, [user.username, history])
  // Etkiler bir şey döndürmemeli: güncel tarayıcılarda scrollIntoView bir Promise döndürür.
  useEffect(() => {
    void endRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'end' })
  }, [history.messages.length])

  const append = (message: ChatMessage, conversationId = history.conversationId) =>
    setHistory((current) => ({
      conversationId: conversationId ?? current.conversationId,
      messages: [...current.messages, message],
    }))

  const send = useMutation({
    mutationFn: (message: string) => api.chat(message, history.conversationId),
    onSuccess: (reply) => {
      append({ id: messageId(), role: 'assistant', text: reply.reply, attachments: reply.attachments }, reply.conversationId)
      const plan = reply.attachments.find((a) => a.type === 'SHIPMENT_PLAN')
      if (plan) setSelectedPlanId(plan.id)
    },
    onError: (error) => {
      append({ id: messageId(), role: 'assistant', text: errorMessage(error), attachments: [], error: true })
    },
  })

  function submit(text: string) {
    const message = text.trim()
    if (!message || send.isPending) return
    append({ id: messageId(), role: 'user', text: message, attachments: [] })
    setInput('')
    send.mutate(message)
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    submit(input)
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      submit(input)
    }
  }

  function newConversation() {
    setHistory({ conversationId: null, messages: [] })
    setSelectedPlanId(null)
    send.reset()
  }

  return (
    <div className={`grid min-h-0 flex-1 ${showMap ? 'lg:grid-cols-[minmax(22rem,2fr)_3fr]' : ''}`}>
      <section aria-label="Sohbet" className="flex min-h-[70dvh] flex-col border-slate-200 bg-white lg:min-h-0 lg:border-r">
        <div className="flex items-center justify-between border-b border-slate-100 px-4 py-2">
          <h1 className="text-sm font-semibold text-slate-700">Asistan</h1>
          <Button variant="secondary" onClick={newConversation} disabled={send.isPending}>
            Yeni sohbet
          </Button>
        </div>
        <div className="flex-1 overflow-y-auto px-4 py-3" aria-live="polite">
          {history.messages.length === 0 && (
            <div className="py-8 text-center">
              <p className="text-sm text-slate-500">Depo hakkında Türkçe sorun. Örnekler:</p>
              <div className="mt-3 flex flex-wrap justify-center gap-2">
                {SUGGESTIONS[user.role].map((suggestion) => (
                  <button
                    key={suggestion}
                    type="button"
                    onClick={() => submit(suggestion)}
                    className="rounded-full border border-slate-300 px-3 py-1 text-sm text-slate-700 hover:bg-slate-50"
                  >
                    {suggestion}
                  </button>
                ))}
              </div>
            </div>
          )}
          <ol className="flex flex-col gap-3">
            {history.messages.map((message) => (
              <li key={message.id} className={message.role === 'user' ? 'flex justify-end' : 'flex flex-col'}>
                {message.role === 'user' ? (
                  <p className="max-w-[85%] rounded-2xl rounded-br-sm bg-slate-900 px-3.5 py-2 text-sm whitespace-pre-wrap text-white">
                    {message.text}
                  </p>
                ) : (
                  <div className="max-w-full">
                    {message.error ? (
                      <ErrorMessage error={new Error(message.text)} />
                    ) : (
                      <p className="rounded-2xl rounded-bl-sm bg-slate-100 px-3.5 py-2 text-sm whitespace-pre-wrap text-slate-900">
                        <RichText text={message.text} />
                      </p>
                    )}
                    {message.attachments.length > 0 && (
                      <AttachmentCards
                        attachments={message.attachments}
                        role={user.role}
                        selectedPlanId={showMap ? selectedPlanId : null}
                        onShowPlan={setSelectedPlanId}
                      />
                    )}
                  </div>
                )}
              </li>
            ))}
          </ol>
          {send.isPending && <Loading label="Asistan düşünüyor…" />}
          <div ref={endRef} />
        </div>
        <form onSubmit={onSubmit} className="flex items-end gap-2 border-t border-slate-200 p-3">
          <label className="sr-only" htmlFor="chat-input">
            Mesaj
          </label>
          <textarea
            id="chat-input"
            rows={2}
            maxLength={MAX_MESSAGE}
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={onKeyDown}
            placeholder="Mesajınızı yazın… (Enter gönderir, Shift+Enter yeni satır)"
            className="min-h-11 flex-1 resize-none rounded-md border border-slate-300 px-3 py-2 text-sm focus:border-slate-500 focus:outline-none focus:ring-2 focus:ring-slate-200"
          />
          <Button type="submit" disabled={send.isPending || input.trim() === ''} className="h-11 px-4">
            Gönder
          </Button>
        </form>
      </section>
      {showMap && <MapPanel planId={selectedPlanId} />}
    </div>
  )
}

function MapPanel({ planId }: { planId: number | null }) {
  const geoJson = useQuery({
    queryKey: ['plan-geojson', planId],
    queryFn: () => api.planGeoJson(planId!),
    enabled: planId !== null,
  })
  return (
    <section aria-label="Harita" className="flex min-h-[60dvh] flex-col bg-slate-50 p-3 lg:min-h-0">
      <h2 className="mb-2 text-sm font-semibold text-slate-700">
        {planId === null ? 'Harita' : `Plan #${planId} rotaları`}
      </h2>
      <div className="min-h-0 flex-1">
        {planId === null && (
          <div className="flex h-full min-h-72 items-center justify-center rounded-lg border border-dashed border-slate-300 text-center text-sm text-slate-500">
            Bir sevkiyat planı önerildiğinde araç rotaları burada görünür.
          </div>
        )}
        {planId !== null && geoJson.isPending && <Loading label="Harita yükleniyor…" />}
        {geoJson.isError && <ErrorMessage error={geoJson.error} />}
        {geoJson.data && <LazyPlanMap geoJson={geoJson.data} className="h-full" />}
      </div>
    </section>
  )
}
