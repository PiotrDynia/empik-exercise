import type { ReactNode } from 'react'
import { MantineProvider, createTheme } from '@mantine/core'
import { type QueryClient, QueryClientProvider } from '@tanstack/react-query'

const theme = createTheme({
  primaryColor: 'indigo',
})

export function AppProviders({ queryClient, children }: { queryClient: QueryClient; children: ReactNode }) {
  return (
    <MantineProvider theme={theme}>
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    </MantineProvider>
  )
}
