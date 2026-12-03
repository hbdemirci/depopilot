import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'
import { sessionStore } from '../auth/session.ts'
import { queryClient } from '../queryClient.ts'

afterEach(() => {
  cleanup()
  sessionStore.clear()
  sessionStorage.clear()
  queryClient.clear()
})
