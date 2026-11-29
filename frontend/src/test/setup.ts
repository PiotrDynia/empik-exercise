import '@testing-library/jest-dom/vitest'
import { afterEach } from 'vitest'
import { cleanup, configure } from '@testing-library/react'

afterEach(() => cleanup())

// The first render in each file also loads the lazy route chunk; with test files running in parallel
// that sometimes took over the default 1 s and made the first findBy* in a file fail at random.
configure({ asyncUtilTimeout: 5000 })

// jsdom lacks these browser APIs; Mantine components rely on them.
Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addEventListener: () => {},
    removeEventListener: () => {},
    addListener: () => {},
    removeListener: () => {},
    dispatchEvent: () => false,
  }),
})

class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}
window.ResizeObserver = ResizeObserverStub

// The router restores scroll position on navigation.
window.scrollTo = () => {}

// Mantine's Combobox scrolls the highlighted option into view.
Element.prototype.scrollIntoView = () => {}
