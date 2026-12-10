import { render } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { RichText } from './RichText.tsx'

describe('RichText', () => {
  it('turns **bold** markers into strong elements', () => {
    const { container } = render(<RichText text="Siparişiniz **Yeni** durumda, **yarın** teslim." />)
    expect(container.textContent).toBe('Siparişiniz Yeni durumda, yarın teslim.')
    expect([...container.querySelectorAll('strong')].map((el) => el.textContent)).toEqual(['Yeni', 'yarın'])
  })

  it('leaves plain text and unmatched markers as they are', () => {
    const { container } = render(<RichText text="2 * 3 = 6, **yarım kalan" />)
    expect(container.textContent).toBe('2 * 3 = 6, **yarım kalan')
    expect(container.querySelector('strong')).toBeNull()
  })

  it('does not interpret HTML in model output', () => {
    const { container } = render(<RichText text={'<img src=x onerror="alert(1)"> **not**'} />)
    expect(container.querySelector('img')).toBeNull()
    expect(container.textContent).toBe('<img src=x onerror="alert(1)"> not')
  })
})
