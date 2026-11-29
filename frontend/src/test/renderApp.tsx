import { render } from '@testing-library/react'
import { RouterProvider, createMemoryHistory } from '@tanstack/react-router'
import { AppProviders } from '../AppProviders'
import { createQueryClient } from '../queryClient'
import { createAppRouter } from '../router'

/** Renders the whole app (router, providers) at the given URL; returns the router to inspect it. */
export function renderApp(url: string) {
  const router = createAppRouter(createMemoryHistory({ initialEntries: [url] }))
  const queryClient = createQueryClient()
  queryClient.setDefaultOptions({ queries: { ...queryClient.getDefaultOptions().queries, retry: false } })
  render(
    <AppProviders queryClient={queryClient} env="test">
      <RouterProvider router={router} />
    </AppProviders>,
  )
  return router
}
