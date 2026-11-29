import type { ReactNode } from 'react'
import { MantineProvider, createTheme } from '@mantine/core'
import { type QueryClient, QueryClientProvider } from '@tanstack/react-query'

const theme = createTheme({
  primaryColor: 'indigo',
})

type Props = {
  queryClient: QueryClient
  children: ReactNode
  /** 'test' turns off Mantine's transitions and portals, so dropdowns are immediately visible in jsdom. */
  env?: 'default' | 'test'
}

export function AppProviders({ queryClient, children, env }: Props) {
  return (
    <MantineProvider theme={theme} env={env}>
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    </MantineProvider>
  )
}
