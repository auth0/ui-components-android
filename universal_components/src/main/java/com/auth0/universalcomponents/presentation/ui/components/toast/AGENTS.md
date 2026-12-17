# Toast guide

Part of the root `AGENTS.md`: its hard rules and the rules for the layers you touch apply here too. This guide covers the one toast only.

- **API:**
  - `Auth0Toast(message: String, modifier, style)` is the toast on its own.
  - `BoxScope.Auth0ToastHost(message: Auth0ToastMessage?, onDismiss, modifier, edge = Auth0ToastEdge.Top)` shows one over a screen. Call it last inside a `Box` that fills the screen.
  - `Auth0ToastMessage(text, style, edge, duration)` is the message. `Auth0ToastMessage(text, icon, edge, duration)` is the success style with another icon, or none.
  - Each message is a new toast (identity by id). Create it when something happens (`UI-8`).
  - `Auth0ToastStyle.Success` (the default, with a check) and `Auth0ToastStyle.Notice` (compact, no icon) are the built-in styles. Use `.copy(…)` for others, and `Auth0ToastIcon.Resource` / `Auth0ToastIcon.Vector` for icons. Colours are functions of `Auth0Color`.
  - Both composables read `Auth0Theme`: compose them inside `Auth0Theme { }`, or they throw (`Auth0Toast` at once; `Auth0ToastHost` when its first toast draws). The library's screens already apply it; an app's own screen needs its own.
  - `onDismiss` must clear the app's message, comparing it with the toast that went (`onDismiss = { gone -> if (toast == gone) toast = null }`). A message the app still holds shows again from the start after a rotation.
  - One toast shows at a time. A new message replaces the old one and starts the time again.
- **Timing.** The numbers live in `ToastBehavior`; change them there, with `ToastBehaviorTest`.
  - A message's own `duration` replaces the default, kept under a cap. Don't raise the cap, and don't add a toast that stays.
  - While a screen reader runs, a toast rests longer, and the system's "Time to take action" can make it longer still, never shorter.
  - A toast shows two lines at most. Swiping toward its edge, or TalkBack's Dismiss action, dismisses it.
- **Structure:**
  - `ToastBehavior` holds the rules (pure).
  - `ToastPresenter` holds the life of a toast: timer, drag, replace, the screen leaving. It is main-thread only, guarded by id, and tested on a virtual clock.
  - `Auth0ToastHost` draws and forwards events. It also owns the rotation check and the system settings it passes in (`ToastSystemSettings.kt`); keep those few lines there, and add no rules to it.
  - A change to timing or lifecycle goes in the presenter, with a test, not in the host.
- **Use:**
  - Sentence case, no full stop.
  - Only for a step that needs no decision. Errors and anything the user must read or act on use inline errors or an error screen.
  - Set the message on the screen the user lands on.
  - A flow host that swaps screens (`SignupHost`) owns a toast meant for the incoming screen, so it outlives the swap.
  - The words must say what the icon says, because TalkBack doesn't read it.
