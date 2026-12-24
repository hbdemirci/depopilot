import { describe, expect, it } from 'vitest'
import { formatDate, formatDay, formatNumber, formatPercent } from './format.ts'

describe('format', () => {
  it('formats server dates without time zone conversion', () => {
    expect(formatDate('2026-12-04')).toBe('4 Ara 2026')
    expect(formatDate('2026-01-09T07:05:59.123')).toBe('9 Oca 2026 07:05')
    expect(formatDate(null)).toBe('—')
  })

  it('leaves the current year out of short dates', () => {
    const year = new Date().getFullYear()
    expect(formatDay(`${year}-12-04`)).toBe('4 Ara')
    expect(formatDay(`${year}-01-09T07:05:59`)).toBe('9 Oca 07:05')
    expect(formatDay(`${year - 1}-12-04`)).toBe(`4 Ara ${year - 1}`)
    expect(formatDay(null)).toBe('—')
  })

  it('formats numbers and percentages in Turkish', () => {
    expect(formatNumber(1512.34)).toBe('1.512,3')
    expect(formatPercent(82.5)).toBe('%83')
  })
})
