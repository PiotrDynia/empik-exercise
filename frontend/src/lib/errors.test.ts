import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { errorMessage, shouldRetry } from './errors'

const apiError = (status: number, code?: string) => new ApiError(status, code, 'x', undefined)

describe('errorMessage', () => {
  it('explains connection and server problems, translates known codes, else uses the fallback', () => {
    expect(errorMessage(apiError(0, 'NETWORK_ERROR'), 'Nie udało się zapisać.')).toMatch(/^Brak połączenia z serwerem/)
    expect(errorMessage(apiError(500, 'INTERNAL_ERROR'), 'Nie udało się zapisać.')).toBe(
      'Nie udało się zapisać. Błąd serwera — spróbuj ponownie za chwilę.',
    )
    expect(errorMessage(apiError(422, 'EMPTY_SELECTION'), 'x')).toBe('Żaden produkt nie pasuje do zaznaczenia')
    expect(errorMessage(apiError(400, 'SOMETHING_NEW'), 'Nie udało się.')).toBe('Nie udało się.')
    expect(errorMessage(new Error('boom'), 'Nie udało się.')).toBe('Nie udało się.')
  })
})

describe('shouldRetry', () => {
  it('never retries client errors; retries others twice', () => {
    expect(shouldRetry(0, apiError(404))).toBe(false)
    expect(shouldRetry(0, apiError(503))).toBe(true)
    expect(shouldRetry(0, apiError(0))).toBe(true)
    expect(shouldRetry(2, apiError(503))).toBe(false)
  })
})
