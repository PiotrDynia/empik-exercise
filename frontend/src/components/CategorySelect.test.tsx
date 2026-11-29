import { describe, expect, it } from 'vitest'
import { fireEvent, render, screen, within } from '@testing-library/react'
import { MantineProvider } from '@mantine/core'
import { useState } from 'react'
import { flattenCategories } from '../api/catalog'
import type { CategoryNode } from '../api/types'
import { CategorySelect } from './CategorySelect'

const node = (id: number, name: string, children: CategoryNode[] = []): CategoryNode => ({ id, name, children })

// 1 root + 1 branch + 150 leaves: more than the 100 options the dropdown used to show.
const leaves = Array.from({ length: 150 }, (_, i) => node(100 + i, `Gatunek ${String(i + 1).padStart(3, '0')}`))
const tree = [node(1, 'Książki', [node(2, 'Literatura', [node(3, 'Kryminał'), ...leaves])]), node(4, 'Muzyka')]
const categories = flattenCategories(tree)

function Harness() {
  const [value, setValue] = useState<string | null>(null)
  return (
    <MantineProvider env="test">
      <CategorySelect label="Kategoria" categories={categories} value={value} onChange={setValue} />
    </MantineProvider>
  )
}

function open() {
  const input = screen.getByLabelText('Kategoria', { selector: 'input' })
  input.focus()
  fireEvent.click(input)
  return input
}

describe('CategorySelect', () => {
  it('lists every category in tree order, not only the first 100', () => {
    render(<Harness />)
    open()

    const names = screen.getAllByRole('option').map((o) => o.textContent)
    expect(names).toHaveLength(categories.length)
    // Parent before children, then the next root last.
    expect(screen.getAllByRole('option')[0]).toHaveAccessibleName('Książki')
    expect(screen.getAllByRole('option')[1]).toHaveAccessibleName('Książki > Literatura')
    expect(screen.getAllByRole('option').at(-1)).toHaveAccessibleName('Muzyka')
    expect(screen.getByRole('option', { name: 'Książki > Literatura > Gatunek 150' })).toBeInTheDocument()
  })

  it('shows the own name indented by depth while browsing', () => {
    render(<Harness />)
    open()

    const option = screen.getByRole('option', { name: 'Książki > Literatura > Kryminał' })
    const visible = within(option).getByText('Kryminał')
    expect(visible).toHaveAttribute('aria-hidden', 'true')
    expect(visible).toHaveAttribute('data-depth', '3') // indented by depth (padding scales with it)
  })

  it('searches the full path and shows it for each match', () => {
    render(<Harness />)
    const input = open()

    fireEvent.change(input, { target: { value: 'kryminał' } })

    const options = screen.getAllByRole('option')
    expect(options).toHaveLength(1)
    expect(options[0]).toHaveTextContent(/^Książki > Literatura > Kryminał$/)

    fireEvent.change(input, { target: { value: 'literatura' } })
    expect(screen.getAllByRole('option')).toHaveLength(152) // the branch and everything under it

    fireEvent.click(screen.getByRole('option', { name: 'Książki > Literatura > Kryminał' }))
    expect(input).toHaveValue('Książki > Literatura > Kryminał')
  })

  it('browses the whole tree again when reopened with a value selected', () => {
    render(<Harness />)
    const input = open()
    fireEvent.change(input, { target: { value: 'kryminał' } })
    fireEvent.click(screen.getByRole('option', { name: 'Książki > Literatura > Kryminał' }))

    open()

    expect(screen.getAllByRole('option')).toHaveLength(categories.length)
    // Browsing view again: the own name, not the full path.
    const kryminal = screen.getByRole('option', { name: 'Książki > Literatura > Kryminał' })
    expect(within(kryminal).getByText('Kryminał')).toHaveAttribute('data-depth', '3')
  })
})
