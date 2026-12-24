import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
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
  const queryClient = useQueryClient()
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
      // Yeni talep: menüdeki sayı ve listeler hemen güncellensin.
      if (reply.attachments.some((a) => a.type === 'PENDING_ACTION')) {
        void queryClient.invalidateQueries({ queryKey: ['approvals'] })
        void queryClient.invalidateQueries({ queryKey: ['plans'] })
      }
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

  const empty = history.messages.length === 0
  const mapOpen = showMap && selectedPlanId !== null

  return (
    <div
      className={`grid min-h-0 flex-1 ${mapOpen ? 'lg:grid-cols-[minmax(22rem,2fr)_minmax(0,3fr)]' : ''}`}
    >
      <section aria-label="Sohbet" className="flex min-h-0 min-w-0 flex-col">
        <div className="flex-1 px-4 md:overflow-y-auto md:px-8" aria-live="polite">
          <div className="mx-auto flex min-h-full max-w-2xl flex-col py-6">
            {empty ? (
              <div className="my-auto">
                <h1 className="text-3xl font-extrabold tracking-tight">Merhaba, {user.fullName}</h1>
                <p className="mt-1 text-muted">Ne yapmak istediğinizi yazın ya da birini seçin.</p>
                <ul className="mt-6 border-t border-line">
                  {SUGGESTIONS[user.role].map((suggestion) => (
                    <li key={suggestion} className="border-b border-line">
                      <button
                        type="button"
                        onClick={() => submit(suggestion)}
                        className="-mx-3 min-h-13 w-[calc(100%+1.5rem)] rounded-lg px-3 pt-0.5 text-left font-semibold text-sign hover:bg-sign-soft"
                      >
                        {suggestion}
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            ) : (
              <>
                <div className="mb-4 flex justify-end">
                  <button
                    type="button"
                    onClick={newConversation}
                    disabled={send.isPending}
                    className="min-h-9 pt-0.5 text-sm font-semibold text-sign underline underline-offset-3 disabled:opacity-50"
                  >
                    Yeni sohbet
                  </button>
                </div>
                <ol className="flex flex-col gap-5">
                  {history.messages.map((message) => (
                    <li key={message.id} className={message.role === 'user' ? 'flex justify-end' : ''}>
                      {message.role === 'user' ? (
                        <p className="max-w-[85%] rounded-2xl rounded-br-md bg-sign-soft px-4 pt-2.5 pb-2 whitespace-pre-wrap">
                          {message.text}
                        </p>
                      ) : (
                        <>
                          {message.error ? (
                            <ErrorMessage error={new Error(message.text)} />
                          ) : (
                            <p className="leading-relaxed whitespace-pre-wrap">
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
                        </>
                      )}
                    </li>
                  ))}
                </ol>
              </>
            )}
            {send.isPending && <Loading label="Asistan düşünüyor…" />}
            <div ref={endRef} />
          </div>
        </div>
        <form onSubmit={onSubmit} className="sticky bottom-0 bg-white px-4 pt-2 pb-4 md:static md:px-8 md:pb-6">
          <div className="mx-auto flex max-w-2xl items-end gap-2 rounded-xl border border-line p-1.5 focus-within:border-sign focus-within:ring-3 focus-within:ring-sign/15">
            <label className="sr-only" htmlFor="chat-input">
              Mesaj
            </label>
            <textarea
              id="chat-input"
              rows={1}
              maxLength={MAX_MESSAGE}
              value={input}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={onKeyDown}
              placeholder="Mesajınızı yazın"
              className="field-sizing-content max-h-40 min-h-10 min-w-0 flex-1 resize-none bg-transparent px-2.5 pt-2.5 pb-1.5 placeholder:text-muted/80 focus:outline-none"
            />
            <Button type="submit" disabled={send.isPending || input.trim() === ''}>
              Gönder
            </Button>
          </div>
        </form>
      </section>
      {mapOpen && <MapPanel key={selectedPlanId} planId={selectedPlanId} onClose={() => setSelectedPlanId(null)} />}
    </div>
  )
}

/** Sohbetteki planın haritası; plan önerilince açılır, kapatılabilir. */
function MapPanel({ planId, onClose }: { planId: number; onClose: () => void }) {
  const [selected, setSelected] = useState<number | null>(null)
  const geoJson = useQuery({ queryKey: ['plan-geojson', planId], queryFn: () => api.planGeoJson(planId) })
  return (
    <section
      aria-label="Harita"
      className="flex h-[65dvh] min-h-0 flex-col border-t border-line p-4 lg:h-auto lg:border-t-0 lg:border-l"
    >
      <div className="mb-3 flex items-center justify-between">
        <h2 className="pt-0.5 font-bold">Plan #{planId} rotaları</h2>
        <button
          type="button"
          onClick={onClose}
          className="min-h-9 pt-0.5 text-sm font-semibold text-sign underline underline-offset-3"
        >
          Haritayı kapat
        </button>
      </div>
      <div className="min-h-0 flex-1">
        {geoJson.isPending && <Loading label="Harita yükleniyor…" />}
        {geoJson.isError && <ErrorMessage error={geoJson.error} />}
        {geoJson.data && <LazyPlanMap geoJson={geoJson.data} selected={selected} onSelect={setSelected} legend />}
      </div>
    </section>
  )
}
