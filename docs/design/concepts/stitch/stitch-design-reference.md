---
name: Fluid Emerald M3 Notes
colors:
  surface: '#faf8ff'
  surface-dim: '#d2d9f4'
  surface-bright: '#faf8ff'
  surface-container-lowest: '#ffffff'
  surface-container-low: '#f2f3ff'
  surface-container: '#eaedff'
  surface-container-high: '#e2e7ff'
  surface-container-highest: '#dae2fd'
  on-surface: '#131b2e'
  on-surface-variant: '#3d4a42'
  inverse-surface: '#283044'
  inverse-on-surface: '#eef0ff'
  outline: '#6d7a72'
  outline-variant: '#bccac0'
  surface-tint: '#006c4a'
  primary: '#006948'
  on-primary: '#ffffff'
  primary-container: '#00855d'
  on-primary-container: '#f5fff7'
  inverse-primary: '#68dba9'
  secondary: '#006c4e'
  on-secondary: '#ffffff'
  secondary-container: '#97f5cc'
  on-secondary-container: '#007353'
  tertiary: '#006194'
  on-tertiary: '#ffffff'
  tertiary-container: '#007bb9'
  on-tertiary-container: '#fdfcff'
  error: '#ba1a1a'
  on-error: '#ffffff'
  error-container: '#ffdad6'
  on-error-container: '#93000a'
  primary-fixed: '#85f8c4'
  primary-fixed-dim: '#68dba9'
  on-primary-fixed: '#002114'
  on-primary-fixed-variant: '#005137'
  secondary-fixed: '#97f5cc'
  secondary-fixed-dim: '#7bd8b1'
  on-secondary-fixed: '#002115'
  on-secondary-fixed-variant: '#00513a'
  tertiary-fixed: '#cce5ff'
  tertiary-fixed-dim: '#93ccff'
  on-tertiary-fixed: '#001d31'
  on-tertiary-fixed-variant: '#004b73'
  background: '#faf8ff'
  on-background: '#131b2e'
  surface-variant: '#dae2fd'
typography:
  display-lg:
    fontFamily: Roboto Flex
    fontSize: 57px
    fontWeight: '400'
    lineHeight: 64px
    letterSpacing: -0.25px
  headline-lg:
    fontFamily: Roboto Flex
    fontSize: 32px
    fontWeight: '500'
    lineHeight: 40px
  headline-lg-mobile:
    fontFamily: Roboto Flex
    fontSize: 28px
    fontWeight: '600'
    lineHeight: 36px
  headline-md:
    fontFamily: Roboto Flex
    fontSize: 24px
    fontWeight: '500'
    lineHeight: 32px
  title-lg:
    fontFamily: Roboto Flex
    fontSize: 22px
    fontWeight: '600'
    lineHeight: 28px
  title-md:
    fontFamily: Roboto Flex
    fontSize: 16px
    fontWeight: '600'
    lineHeight: 24px
    letterSpacing: 0.15px
  body-lg:
    fontFamily: Roboto Flex
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
    letterSpacing: 0.5px
  body-md:
    fontFamily: Roboto Flex
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
    letterSpacing: 0.25px
  body-sm:
    fontFamily: Roboto Flex
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 16px
    letterSpacing: 0.4px
  label-lg:
    fontFamily: Roboto Flex
    fontSize: 14px
    fontWeight: '500'
    lineHeight: 20px
    letterSpacing: 0.1px
  label-md:
    fontFamily: Roboto Flex
    fontSize: 12px
    fontWeight: '500'
    lineHeight: 16px
    letterSpacing: 0.5px
  label-sm:
    fontFamily: Roboto Flex
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 16px
    letterSpacing: 0.5px
rounded:
  sm: 0.5rem
  DEFAULT: 1rem
  md: 1.5rem
  lg: 2rem
  xl: 3rem
  full: 9999px
spacing:
  gutter: 1rem
  margin: 1rem
  margin-tablet: 1.5rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 1rem
  space-lg: 1.5rem
  space-xl: 2rem
---

## Brand & Style

This design system delivers an intelligent, serene, and ergonomic note-taking experience rooted in canonical Material 3 conventions. It synthesizes natural organic growth with computational clarity: the emerald core anchors productivity and quiet contemplation, while generative AI capabilities are presented as seamless native extensions rather than intrusive overlays.

The emotional signature is dependable, lightweight, and focused. The aesthetic combines modern Android system surfaces, dynamic variable typography, and approachable pill geometries to ensure thumb-friendly touch targets and rapid content scanning across dense hierarchies.

## Colors

Color follows dynamic tonal palettes inspired by Material You tonal spot mapping:

- **Primary (`#059669`)**: Serves as the key brand action color. Used for active selection states, high-priority buttons, generative summaries, and the signature Floating Action Button (FAB).
- **Secondary (`#047857`)**: A deeper emerald tone used for tonal containers, secondary actions, and grounded metadata chips.
- **Tertiary (`#0284C7`)**: A complementary sky-cyan assigned strictly to AI synthesis affordances, cross-note vector queries, and generative suggestions, distinguishing ambient knowledge tools from standard user text.
- **Neutral (`#0F172A`)**: High-contrast slate neutral. In light mode, it generates surface containers from crisp off-white (`#F8FAFC`) through soft slate tinted layers (`#F1F5F9`, `#E2E8F0`).

Surface mapping follows Material 3 container roles (`surface`, `surface-container-low`, `surface-container`, `surface-container-high`) rather than stark borders.

## Typography

Typography relies on `Roboto Flex` across all roles, leveraging variable optical sizing (`opsz`), variable weight axes, and subtle tracking adjustments to mirror canonical Android Material 3 specs.

- **Headlines & Titles**: Deliver clear visual hierarchy with tighter letter tracking and deliberate weight stepping (`500` to `600`) to anchor note titles and dynamic search cards.
- **Body Text**: Tuned for maximum sustained reading comfort with 150% line-height proportions (`24px` line-height on `16px` size) and loose character spacing.
- **Labels**: Render badges, timestamps, token counts, and interactive chip titles with compact, crisp vertical footprints.

## Layout & Spacing

The layout model uses a responsive fluid grid optimized for native handheld ergonomics:

- **Mobile (<600dp)**: 4-column fluid grid, `16px` (`1rem`) outer margins, `16px` gutters. Single-column stacked note feed or dual-column staggered card layout.
- **Tablet & Foldables (600dp–840dp)**: 8-column layout, `24px` (`1.5rem`) margins. Supports side-by-side pane arrangements (note list on left, editor or AI scratchpad on right).
- **Desktop & DeX (>840dp)**: 12-column layout with a fixed rail navigation and adaptive 2-to-3 pane structural columns.

Spacing maintains strict vertical rhythm based on multiples of `4px` (`0.25rem`), prioritizing reachable touch zones (minimum `48dp` tap targets) along the bottom half of mobile displays.

## Elevation & Depth

Depth is established primarily via **Tonal Surfaces** complemented by low-opacity, ambient colored shadows:

- **Surface Level 0 (Base Canvas)**: `#F8FAFC`, flat, 0dp elevation.
- **Surface Level 1 (Cards, Search Bars)**: `#F1F5F9`, ambient shadow `0px 1px 3px rgba(15, 23, 42, 0.08)`.
- **Surface Level 2 (Scrolled Top App Bar, Chips)**: `#E2E8F0`, subtle tonal separation.
- **Surface Level 3 (Floating Action Button, Modals)**: Lifted with `0px 4px 12px rgba(5, 150, 105, 0.16)` using an emerald tint to signify interactivity.
- **Surface Level 4 (Bottom Sheets, AI Synthesis Drawer)**: `0px 8px 24px rgba(15, 23, 42, 0.12)`, featuring a rounded top contour resting above the system nav bar.

## Shapes

The design system embraces Material 3 pill geometry (`level 3`):

- **Buttons & Filter Chips**: Fully rounded pill shapes (`border-radius: 9999px` / `1rem` on base components).
- **Cards & Note Tiles**: Smooth continuous curves (`rounded-lg` / `2rem`), softening the screen grid and feeling tactile.
- **Modal Sheets & Overlays**: Prominent upper corner radius (`rounded-xl` / `3rem`) creating a welcoming sheet presentation.
- **Floating Action Button (FAB)**: Large squircle or pill format (`rounded-lg` / `28dp`), honoring standard Android M3 design guidelines.

## Components

- **Floating Action Button (FAB)**: Primary creation button (`56dp` or extended `96dp` pill) docked to bottom right. Emerald fill (`#059669`) with white vector icon and label, lifting on press via dynamic elevation.
- **AI Query Bar & Badges**: Compact pill-shaped search bar nestled under the top app bar or anchored above the software keyboard. Tertiary blue (`#0284C7`) sparkle badge denotes generative mode.
- **Cards (Note Tiles)**: Elevated or filled variant with `2rem` rounded corners. Tonal background `#F1F5F9` in light mode. Contains title, excerpt, metadata chip row, and an optional mini AI summary preview box.
- **Chips**: Filter and synthesis chips feature `9999px` border-radius, `8px` horizontal padding, and low-contrast borders. Active states fill with primary tint.
- **Input Fields**: Material 3 filled text fields with rounded tops (`1rem`) and bottom indicator stroke, or containerless plain-text writing canvas for distraction-free note creation.
- **Checkboxes & Radios**: Emerald filled selection states with smooth scale-in animation and circular touch ripple feedback (`40dp` ripple bounds).
- **Interactive Sheets (Bottom Sheets)**: Drag-handle enabled sheets with `3rem` upper radii, housing generative AI outlines, semantic tag trees, and note contextual actions.