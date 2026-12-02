# Design

**Current direction: service-style** (Zach, 2026-12-01). It uses NHS and GOV.UK service patterns with Trailmark green
and Atkinson Hyperlegible Next, which is self-hosted. Their patterns only: none of their logos or names.

- **Reference canvas:** https://claude.ai/artifact/BNVu4Gnw6bCmRYf7mJnMbp. Home, results and listing pages at 390px.
- **Tokens:** at the top of [web/src/index.css](../../web/src/index.css). Dark mode has its own token block and is kept
  at AA contrast.
- **Before and after at 390px:** [screenshots/](screenshots/). They were taken from local data, so a few test rows
  show.

| Token        | Value     | Used for                          |
| ------------ | --------- | --------------------------------- |
| Text         | `#0b0c0c` | Body text, help bar               |
| Page         | `#f4f3ef` | Page background                   |
| Header green | `#2f5d3a` | Header, primary buttons           |
| Header edge  | `#1f3f27` | 6px border under the header       |
| Links        | `#1d4f91` | Links                             |
| Focus        | `#ffdd00` | Focus highlight (yellow and black) |
| Emergency    | `#d4351c` | Call 911                          |

Buttons are square, at least 48px tall, with a 3px shadow. Body text is 19px; headings are bold sans.

## Earlier work

[prototypes.html](prototypes.html) holds the first three directions from 2026-11-30, including B · Trail, which
shipped first and was replaced by this one.
