# Chat card themes — design rules

Reward themes are small animated scenes shown on the right side of a person's chat card, in everyone else's chat list.
Read this file before designing, adding or changing a theme. iPhone and Android must stay identical.

## 1. Where the code lives

| What | iPhone | Android |
|---|---|---|
| Theme list, unlock counts | `iTeam/Features/Rewards/RewardThemes.swift` → `RewardTheme.all` | `RewardThemes.kt` → `Rewards.all` |
| Drawing | `ThemePainter.paint` (SwiftUI `Canvas`) | `DrawScope.paintTheme` (Compose `Canvas`) |
| Card backdrop | `ThemeCardBackdrop` + `ThemeRowBackground` | `ThemeCardBackdrop` |
| Shown in chat list | `ChatListView` → `.modifier(ThemedRow(theme:))` (uses `listRowBackground`) | `Chats.kt` → `peerTheme` |
| Rewards screen | `RewardsView` | `RewardsScreen` |
| Sync | relay public record `Theme`, id `th-<userID>`; referrals `Referral`, id `ref-<userID>` | same |

## 2. How a theme sits on the card (layout rules)

- **Edge to edge:** the scene reaches the card's right edge and the full row height. No gap on the right, top or bottom.
- **Follows the card's curve:** the first and last rows are clipped by the card's rounded corners.
  - iPhone does this by drawing the scene as the row's `listRowBackground`, never as a background of the row content (which leaves a gap before the chevron).
  - Android does it by clipping the whole card.
- **Width:** a fixed 210 pt/dp on the right side. The left part fades in with a gradient mask (clear → 90% → 100%) so the name and message stay readable.
- **Opacity:** 0.9 on the card, 1.0 in the Rewards screen.
- **Time label:** when a card has a theme, the time gets a soft white pill or glow behind it so it can be read on dark scenes.
- **Groups never show a theme.** Only direct chats show the other person's chosen theme.
- **Never** cover the avatar, the name or the unread badge.

## 3. Drawing rules

- Draw only with code shapes on a `Canvas`: ellipses, rectangles, paths and curves. No images, no emoji, no fonts. This keeps the scenes tiny and identical on both platforms.
- **Main subject in the right 40%** of the scene (x ≥ 0.55·w), because the left part is faded.
- **Motion:**
  - Gentle and slow, at about 12 frames a second (`TimelineView(.animation(minimumInterval: 1/12))` on iPhone).
  - Loops must be seamless: use `sin(t…)` or `(t·speed) mod 1`.
  - Draw one still frame (t = 0) when Reduce Motion is on, and for locked tiles.
- **Cheap to draw:** at most about 12 moving pieces per scene, and no view per piece.
- **Colours** come from the soft palette below, written as hex. Dark skies (night, space, forest) are allowed, because the time pill keeps the time readable.
- **Only original art.** Never use known characters, mascots, logos, brands, flags or religious symbols. Never use a person as a "prize".
- The same scene must look the same on both platforms. Keep the same fractions of w/h, and on Android multiply pixel sizes by `density`.

### Palette in use

| Use | Hex |
|---|---|
| Soft blue skies | E6F1FB, B5D4F4 |
| Greens | EAF3DE, C0DD97, 97C459, 639922 |
| Night | 26215C, 3C3489, 042C53, 04342C |
| Water | 85B7EB, 378ADD, 185FA5, 5DCAA5 |
| Warm | FAC775, EF9F27, F5C4B3, F0997B |
| Pinks | FBEAF0, F4C0D1, ED93B1, D4537E |
| Accent red | E24B4A |

### Parts already available

`sun(col)`, `moon`, `stars`, `waves(col)`, `sand(col)`, `grass(col)`, `hills(col)`, `dunes(col)`, `mountains(col)`, `palm`, `tree(col)`, `pines`, `dog`, `cat`, `camel`, `sailboat`, `birds`, `snow`, `petals`, `leaves`, `fireflies`, `balloons`, `lighthouse`, `rain`, `fish`, `bubbles`, `rocket`, `aurora`, `domes`, `hearts`.
A new theme should reuse parts where possible. A new part must be added on both platforms in the same release.

## 4. The themes

| # | Name | Unlock (people joined) | Sky | Parts | Tier |
|---|---|---|---|---|---|
| 1 | Tropical shore | 1 | E6F1FB | sun, waves, sand, palm | Standard |
| 2 | Morning meadow | 3 | EAF3DE | sun, hills, grass, tree, birds | Standard |
| 3 | Night lake | 5 | 26215C | stars, moon, mountains, waves | Standard |
| 4 | Garden friends | 8 | EAF3DE | grass, tree, dog | Standard |
| 5 | Desert dusk | 10 | F5C4B3 | sun, dunes, camel | Standard |
| 6 | Ocean sail | 15 | B5D4F4 | sun, birds, waves, sailboat | Standard |
| 7 | Snowy pines | 20 | E6F1FB | mountains, sand, pines, snow | Standard |
| 8 | Cherry blossom | 25 | FBEAF0 | hills, tree, petals | Standard |
| 9 | Cosy cat | 30 | FAECE7 | sand, cat | Standard |
| 10 | Firefly forest | 40 | 04342C | pines, grass, fireflies | Standard |
| 11 | Balloon sky | 50 | E6F1FB | sun, hills, balloons | Standard |
| 12 | Lighthouse | 60 | 3C3489 | stars, waves, lighthouse | Standard |
| 13 | Rainy day | 70 | D3D1C7 | hills, rain | Standard |
| 14 | Autumn leaves | 80 | FAEEDA | hills, tree, leaves | Standard |
| 15 | Koi pond | 90 | 9FE1CB | waves, fish | Standard |
| 16 | Mountain sunrise | 100 | FAC775 | sun, mountains, birds | Standard |
| 17 | Starry rocket | 125 | 042C53 | stars, moon, rocket | Standard |
| 18 | Under the sea | 150 | 185FA5 | bubbles, fish, sand | Standard |
| 19 | Northern lights | 175 | 04342C | stars, aurora, mountains | Standard |
| 20 | Golden palace | 200 | FAC775 | sun, domes, birds, sand | Standard |
| 21 | Flying hearts | 300 | FBEAF0 | hearts (9 small hearts rising and swaying, fading at the top) | **Premium** |

## 5. Unlock rules

- A theme unlocks when `referrals ≥ unlockAt`. Every person who enters your 6-letter reference code once counts as one referral.
- **Premium themes:** id > 20.
  - They always need more shares than the last standard theme: 300 and up, rising by about 50–100 each.
  - They show a gold **Premium** tag (a crown on iPhone, a star on Android) on the Rewards tile.
- **Everything unlocked:** the owner, co-owners, family and friends get every theme free.
  - iPhone: `Store.shared.hasExtras`.
  - Android: `Rewards.allUnlocked` (Chairman and `Chairman.people`).
- Counts and texts use `RewardTheme.all.count` / `Rewards.all.size`, never a fixed "20".
- Ids are permanent. Never reuse or renumber an id, because people's chosen theme is stored by id on the relay.

## 6. Checklist for a new theme

1. Choose the next id, a short name (two words), an unlock count and the tier.
2. Sketch it with existing parts first. Add a new part only if needed, on **both** platforms.
3. Add it to `RewardTheme.all` (Swift) and `Rewards.all` (Kotlin) with the same id, name, unlockAt, sky and parts.
4. Check it in all three looks (Prism Glass, Zen Calm, Pastel Breeze), in light and dark, and with Reduce Motion on.
5. Check a themed card at the top and bottom of the list: the scene must curve with the card and reach the edge.
6. Check that the time is readable and nothing covers the name, avatar or badge.
7. Add a row to the table in section 4 of this file.
8. Release iPhone and Android together. Older apps simply show no scene for an id they don't know.

## Rule: every scene fills the whole tile
- Landscapes (mountains, aurora, sea, city…) must span x = 0 → full width and reach the bottom edge. Never draw a scene only in the right half — on wide phones it looks "half done" (Northern lights bug, Dec 2026).
- Check each new theme on a narrow and a wide row (iPhone mini / Pro Max, small and large Android) before shipping.
