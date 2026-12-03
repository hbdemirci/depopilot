import { describe, expect, it } from 'vitest'
import { formatDate, formatRatio, formatSigned, formatSignedPercent } from './format.ts'

describe('format', () => {
  it('formats server dates without time zone conversion', () => {
    expect(formatDate('2026-12-04')).toBe('4 Ara 2026')
    expect(formatDate('2026-01-09T07:05:59.123')).toBe('9 Oca 2026 07:05')
    expect(formatDate(null)).toBe('—')
  })

  it('formats signed differences in Turkish', () => {
    expect(formatSignedPercent(-18.24)).toBe('−%18,2')
    expect(formatSignedPercent(5)).toBe('+%5')
    expect(formatSignedPercent(null)).toBe('%0')
    expect(formatSigned(-1)).toBe('−1')
    expect(formatSigned(0)).toBe('0')
    expect(formatRatio(0.825)).toBe('%83')
  })
})
