import { Anchor, type AnchorProps } from '@mantine/core'
import type { ComponentPropsWithRef } from 'react'

/** Mantine's polymorphic Anchor is too generic for the router's createLink; this pins it to a plain <a>. */
export function MantineAnchor(props: AnchorProps & ComponentPropsWithRef<'a'>) {
  return <Anchor component="a" {...props} />
}
