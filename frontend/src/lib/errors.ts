import { ApiError, NETWORK_ERROR } from '../api/client'
import { pl } from '../i18n/pl'

/**
 * A Polish message for any error: no connection, a server failure, or a known API error code;
 * otherwise the given fallback that says what failed ("Nie udało się zapisać produktu.").
 */
export function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === NETWORK_ERROR) return pl.errors.NETWORK_ERROR
    if (error.status >= 500) return `${fallback} ${pl.errors.SERVER_ERROR}`
    const known = error.code ? (pl.errors as Record<string, string | undefined>)[error.code] : undefined
    if (known) return known
  }
  return fallback
}

/** Retrying a 4xx can't help (the request itself is wrong, or the thing doesn't exist): fail fast. */
export function shouldRetry(failureCount: number, error: unknown): boolean {
  if (error instanceof ApiError && error.status >= 400 && error.status < 500) return false
  return failureCount < 2
}
