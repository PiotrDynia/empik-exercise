import { createLink } from '@tanstack/react-router'
import { MantineAnchor } from './MantineAnchor'

/** Mantine Anchor as a type-safe router link (checked `to` and `params`). */
export const AnchorLink = createLink(MantineAnchor)
