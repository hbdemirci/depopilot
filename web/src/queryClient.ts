import { QueryClient } from '@tanstack/react-query'
import { ApiError } from './api/client.ts'

export function createQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 15_000,
        refetchOnWindowFocus: false,
        // Yetki/bulunamadı hataları tekrar denenmez.
        retry: (failureCount, error) =>
          !(error instanceof ApiError && error.status >= 400 && error.status < 500) && failureCount < 2,
      },
      mutations: { retry: false },
    },
  })
}

export const queryClient = createQueryClient()
