import { QueryClient } from '@tanstack/react-query'
import { shouldRetry } from './lib/errors'

export function createQueryClient() {
  return new QueryClient({
    defaultOptions: {
      // No retries on 4xx: a missing product shows "not found" at once, not after three backoffs.
      queries: { staleTime: 30_000, refetchOnWindowFocus: false, retry: shouldRetry },
    },
  })
}
