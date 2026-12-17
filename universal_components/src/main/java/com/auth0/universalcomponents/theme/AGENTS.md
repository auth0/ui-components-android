# Theme and design tokens guide

Part of the root `AGENTS.md`: its hard rules and the rules for the layers you touch apply here too. This guide covers the theme and its tokens only.

- **Wrapping.** `Auth0Theme(configuration = Auth0ThemeConfiguration.Default, darkTheme: Boolean? = null) { … }` wraps every library screen. Each public screen applies it from its `themeConfiguration` parameter (`UI-8`).
- **Reading.** Inside it, read tokens with `Auth0Theme.colors`, `.typography`, `.shapes`, `.dimensions`, `.sizes` and `.brand`. Outside it, `LocalAuth0Theme` throws.
- **Overriding.** `Auth0ThemeConfiguration(color, typography, shapes, dimensions, sizes, brand)` takes nullable groups. A `null` group uses the built-in one.
- **Dark mode.**
  - The library's screens call `Auth0Theme` without `darkTheme`, so they always follow the system. Only `Auth0Theme { }` itself takes `darkTheme`.
  - An app's colour set is used as-is in both modes. To force dark in a library screen, pass `Auth0Color.dark()`.
  - Foreground colours an app's colour set leaves `Unspecified` are filled from the built-in set that suits that set's surfaces: the dark set when `backgroundLayerBase` has a luminance below 0.5, otherwise the light one.
- **Material bridge.** A subset of the tokens is bridged into `MaterialTheme` colours, typography (not `helper` or `overline`) and shapes (not `none` or `full`). Other Material slots keep Material's defaults. Read Auth0 tokens through `Auth0Theme`, never `MaterialTheme`.

**Token groups.** The defaults live in `theme/` and nowhere else: read them there, not from a copy.

- `Auth0Color` (`light()` and `dark()`; the `foreground*` tokens default to `Color.Unspecified`), `Auth0Typography` (Inter; text styles carry no colour), `Auth0Dimensions` (spacing), `Auth0Sizes`, `Auth0Shapes`, `Auth0Brand` (`logo`, `logoDescription`, `logoTint`).
- Only Auth0's own default logo is tinted or named "Auth0" by default.
- `Auth0ThemeTokensTest` and `Auth0ToastMessageTest` pin some of the defaults.
- detekt's `MagicNumber` rule skips `Auth0Sizes.kt`, `Auth0Dimensions.kt`, `Auth0Color.kt` and `Auth0Shapes.kt`, so design values belong there. Behaviour constants go in named properties (as in `ToastBehavior`) (`UI-1`, `UI-2`).
