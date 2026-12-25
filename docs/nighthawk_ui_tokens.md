# Nighthawk shared UI tokens (Phase 1)

Cross-platform chrome contract.

| Token | Value | Notes |
|-------|-------|--------|
| Back / close icon | 24×24 | Template tint |
| Hit target | 44×44 | Minimum |
| Top bar horizontal inset | 13 / spacingTiny–Small | |
| Content below TopBar | 8 | No status-bar-sized pads |
| Brand heading (no TopBar) | 16 top | Never magic 44 |
| Tab logo header | ~105 (iOS `.tabHeader`) | Match Android branding |
| Title color | parmaviolet / secondaryTitleText | |
| Fold / Duo expanded gate | 600dp / 600pt | `NighthawkExpandedWidth` / `NighthawkLayout.expandedWidth` |
| Fold rail width | 80dp / 80pt | Leading nav |
| Rail and QR top inset | **48dp / 48pt** | Top inset for rail + wallet QR stack |

## Roles

1. **TopBar** — back/close + optional title  
2. **BrandHeader** — logo on hubs  
3. **Heading** — symbol + title; `compact: true` when TopBar present  

iOS: `UIComponents/NighthawkTopBar.swift`  
Android: `ui-design-lib/.../component/TopBar.kt`

## Selected-pill language (Chat vs Money)

Chat and Wallet share the same **selected-chip** shape language (translucent fill ≈ 0.38, stroke ≈ 0.55, **8dp corners** like Material FilterChip / Channels·Direct — not capsules), but **hue must follow domain**:

| Surface | Hue | Token | Do not use |
|---------|-----|-------|------------|
| Chat — Channels / Direct / `#channel` | Magenta / pink | `secondaryContainer` (Cyberpunk `#73266A`, Paper `#F0CFE4`) | Teal/cyan |
| Wallet — **Request / Receive / Send** | Teal / cyan | `primary` (Cyberpunk `#5CE1FF`, Paper `#00667F`, Stealth accent teal) | Chat magenta |

**Why:** Magenta reads as messaging/chrome; teal/cyan is the money accent (balance CTAs, fees, transfers). Mixing them makes Wallet feel like Chat.

Wallet hub labels are short: **Request**, **Receive**, **Send** (one horizontal row of three equal chips, that order). Keep longer “Send money” / “Receive money” copy for dedicated flow titles, not the hub chips.

Wallet QR: receive glyph stacked **above** scan on the **top-right**, with standard screen margin on top and trailing (`screen_standard_margin` / 25).

## The two drawn themes

Cyberpunk is neon chalk on a blackboard. Paper is the same hues in colored pencil on paper. Stealth, Light and Midnight have none of this: there `LocalSketch` is null and the components below are Material's own.

**One rule for a stroke.** A path gets a small seeded wobble and is stroked twice through one tile of grain. A fill is the same tile over a flat shade, so a word never sits on a hole. Lines are built once per size and kept, so scrolling doesn't build them again.

| Where | What it draws |
|-------|---------------|
| Main button | Solid color with a torn edge |
| Wallet Request / Receive / Send, picked chips | Outline with hatching |
| Other buttons, cards, fields, dialogs | One uneven outline on a flat ground |
| Divider, top of the tab bar | One line |
| Open tab | One short, thick stroke |
| Sync timeline | Short dabs |
| Opening, PIN, first screen | The street drawing, in full |
| Wallet home | The street, at 15% and only above the balance (`STREET_BEHIND_WALLET` turns it off) |
| Sending, sent, failed | The wing and its trail |

**Where it never goes:** amounts, addresses, transaction ids, seed words, QR codes, error text and chat text stay clean type on a flat ground.

**Reduced motion** shows lines and trails already drawn. **More contrast** (Android 14 and later) switches the grain and the drawings off and makes lines solid. `DrawnThemeContrastTest` fails when a text color drops under 4.5:1.

Use the components in `ui-design-lib/.../design/component` (`Button`, `OutlinedButton`, `FilterChip`, `OutlinedTextField`, `RadioButton`, `Checkbox`, `Switch`, `Card`, `AlertDialog`, `LinearProgressIndicator`, `HorizontalDivider`) instead of Material's, and the drawing itself lives in `ui-design-lib/.../design/sketch`. Ask `StatusInk.on(surface)` for green, amber and red.
