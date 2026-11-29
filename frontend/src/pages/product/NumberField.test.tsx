import { describe, expect, it } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import { MantineProvider } from '@mantine/core'
import { useState } from 'react'
import type { EffectiveAttribute } from '../../api/types'
import { NumberField } from './NumberField'

const klasa: EffectiveAttribute = {
  id: 9,
  code: 'klasa_9',
  name: 'Klasa 9', // says nothing about the type: the field itself must
  type: 'NUMBER',
  multiValued: false,
  required: false,
  inherited: false,
  definedInCategoryId: 1,
  definedInCategoryName: 'Książki',
}

function Harness({ attribute, onValue }: { attribute: EffectiveAttribute; onValue?: (v: string[]) => void }) {
  const [value, setValue] = useState<string[]>([])
  return (
    <MantineProvider env="test">
      <NumberField
        attribute={attribute}
        value={value}
        onChange={(v) => {
          setValue(v)
          onValue?.(v)
        }}
      />
    </MantineProvider>
  )
}

describe('NumberField', () => {
  it('looks like a number field: format placeholder and a "123" marker', () => {
    render(<Harness attribute={klasa} />)

    expect(screen.getByLabelText('Klasa 9')).toHaveAttribute('placeholder', 'Liczba, np. 12,5')
    expect(screen.getByLabelText('Klasa 9')).toHaveAttribute('inputmode', 'decimal')
    expect(screen.getByText('123')).toBeInTheDocument()
  })

  it('drops letters as they are typed and says why', () => {
    let last: string[] = []
    render(<Harness attribute={klasa} onValue={(v) => (last = v)} />)
    const input = screen.getByLabelText('Klasa 9')

    fireEvent.change(input, { target: { value: 'abc12,5' } })

    expect(input).toHaveValue('12,5')
    expect(last).toEqual(['12,5'])
    expect(screen.getByText(/przyjmuje tylko liczby/)).toBeInTheDocument()

    fireEvent.change(input, { target: { value: '12,55' } })
    expect(screen.queryByText(/przyjmuje tylko liczby/)).not.toBeInTheDocument()
  })

  it('flags a value that is still not a number when leaving the field', () => {
    render(<Harness attribute={klasa} />)
    const input = screen.getByLabelText('Klasa 9')

    fireEvent.change(input, { target: { value: '1,2,3' } })
    expect(screen.queryByText('Nieprawidłowa liczba')).not.toBeInTheDocument() // not while typing
    fireEvent.blur(input)
    expect(screen.getByText('Nieprawidłowa liczba')).toBeInTheDocument()

    fireEvent.change(input, { target: { value: '1,23' } })
    fireEvent.blur(input)
    expect(screen.queryByText('Nieprawidłowa liczba')).not.toBeInTheDocument()
  })

  it('multi-valued: filters typing and refuses a tag that is not a number', () => {
    let last: string[] = []
    render(<Harness attribute={{ ...klasa, multiValued: true }} onValue={(v) => (last = v)} />)
    const input = screen.getByLabelText('Klasa 9', { selector: 'input' })
    input.focus()

    fireEvent.change(input, { target: { value: 'x7,5' } })
    expect(input).toHaveValue('7,5')
    fireEvent.keyDown(input, { key: 'Enter' })
    expect(last).toEqual(['7,5'])

    fireEvent.change(input, { target: { value: '1,2,3' } })
    fireEvent.keyDown(input, { key: 'Enter' })
    expect(last).toEqual(['7,5'])
    expect(screen.getByText('„1,2,3” nie jest liczbą')).toBeInTheDocument()
  })
})
