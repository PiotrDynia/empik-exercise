import { describe, expect, it } from 'vitest'
import { isValidEan13 } from './ean'

describe('isValidEan13', () => {
  it('accepts a correct check digit and rejects anything else', () => {
    expect(isValidEan13('5901234123457')).toBe(true)
    expect(isValidEan13('5901234123458')).toBe(false)
    expect(isValidEan13('590123412345')).toBe(false)
    expect(isValidEan13('590123412345a')).toBe(false)
  })
})
