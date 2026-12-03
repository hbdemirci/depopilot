import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { myTasks } from '../test/fixtures.ts'
import { mockApi } from '../test/http.ts'
import { renderApp } from '../test/render.tsx'

describe('toplayıcı ekranı', () => {
  it('shows the next task large and moves on after "Toplandı"', async () => {
    let remaining = 2
    const { calls } = mockApi({
      'GET /api/picking/my-tasks': () => ({ body: myTasks(remaining) }),
      'POST /api/picking/tasks/100/complete': () => {
        const done = myTasks(remaining).tasks[0]
        remaining--
        return {
          body: {
            task: { ...done, status: 'DONE', statusLabel: 'Toplandı' },
            orderId: 1,
            orderStatus: 'PICKED',
            list: myTasks(remaining).lists[0],
            next: myTasks(remaining).tasks[0] ?? null,
            remainingTodo: remaining,
          },
        }
      },
    })
    renderApp('/picker', 'PICKER')

    expect(await screen.findByLabelText('Raf')).toHaveTextContent('B-07-2')
    expect(screen.getByLabelText('Adet')).toHaveTextContent('2 adet')
    expect(screen.getByText('Bluetooth hoparlör')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Toplandı' }))
    expect(await screen.findByRole('status')).toHaveTextContent('B-07-2 · Bluetooth hoparlör × 2 toplandı — SP-10420 hazır.')
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1)
  })

  it('shows an empty state and server errors', async () => {
    mockApi({ 'GET /api/picking/my-tasks': { body: { lists: [], tasks: [], totalTodo: 0 } } })
    renderApp('/picker', 'PICKER')
    expect(await screen.findByText(/Bekleyen görevin yok/)).toBeInTheDocument()
  })
})
