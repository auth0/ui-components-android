# Auth0 Android Universal Components - Code Examples

This guide provides practical code examples demonstrating how to use the Auth0 Android Universal Components
SDK in your application.

> **SDK version:** these components are built on **Auth0.Android `5.0.0-beta.6`**, a pre-release.

## Table of Contents

- [Initialization](#initialization)
- [Using Universal Components](#using-universal-components)
- [Theme Customization](#theme-customization)
- [Embedded Login](#embedded-login)
- [Toast](#toast)
- [Support](#support)


## Initialization

The simplest way to initialise the SDK is by providing the default values:

```kotlin

private val account: Auth0 by lazy {
    Auth0.getInstance(
        getString(R.string.com_auth0_client_id),
        getString(R.string.com_auth0_domain)
    )
}

private val credentialsManager: CredentialsManager by lazy {
    CredentialsManager(
        AuthenticationAPIClient(account),
        SharedPreferencesStorage(this)
    )
}

// Initialize Auth0 Universal Components
Auth0UniversalComponents.initialize(
    context = context,
    account = account,
    tokenProvider = DefaultTokenProvider(credentialsManager),
    scheme = getString(R.string.com_auth0_scheme)
)
```

### CustomTokenProvider

User can provide their own instance of `TokenProvider` to handle token management.

```Kotlin

class CustomTokenProvider : TokenProvider {

    override suspend fun fetchCredentials(): Credentials {
        //  Implementation
    }

    override suspend fun fetchApiCredentials(audience: String, scope: String? = null): APICredentials {
        // Implementation
    }

    override suspend fun saveApiCredentials(audience: String, credentials: APICredentials) {
        // Implementation
    }
}


// Initialize Auth0 Universal Components
Auth0UniversalComponents.initialize(
    context = context,
    account = account,
    tokenProvider = CustomTokenProvider(),
    scheme = getString(R.string.com_auth0_scheme)
)

```

### PasskeyConfiguration

Configuring the `PasskeyConfiguration` class while initializing the SDK will let the user control
the passkey management within the SDK

```Kotlin

val passkeyConfiguration = PasskeyConfiguration(
    credentialManager = credentialManager, // User's instance of AndroidX Credentials manager
    connection = connection, // Your custom Auth0 DB connection
    userIdentity = userIdentity // userIdentity if the user is logged in with a linked account
)

// Initialize Auth0 Universal Components
Auth0UniversalComponents.initialize(
    context = context,
    account = account,
    tokenProvider = CustomTokenProvider(),
    scheme = getString(R.string.com_auth0_scheme),
    passkeyConfiguration = passkeyConfiguration
)

```

## Using Universal Components

The simplest way to add UI components to your app is to call the `AuthenticatorSettingsComponent` composable function from your application. The SDK will handle all the internal navigation.

```kotlin
@Composable
fun MFASettingsScreen() {
    // User application screen composable
    AuthenticatorSettingsComponent()
}
```

## Theme Customization

The SDK supports full theme customization through `Auth0ThemeConfiguration`. You can customize colors, typography, shapes, dimensions, and sizes to match your brand.

The theming system follows the same pattern as Material3's `MaterialTheme`:
- `Auth0Theme { }` — composable that provides theme tokens to all descendants
- `Auth0Theme.colors`, `Auth0Theme.typography`, etc. — accessors for reading tokens inside composables

### Default Theme

When no configuration is provided, the component uses the default Auth0 theme:

```kotlin
@Composable
fun MFASettingsScreen() {
    AuthenticatorSettingsComponent()
}
```

### Custom Brand Colors

Override specific color tokens using `Auth0Color.light().copy(...)`:

```kotlin
@Composable
fun MFASettingsScreen() {
    AuthenticatorSettingsComponent(
        themeConfiguration = Auth0ThemeConfiguration(
            color = Auth0Color.light().copy(
                backgroundPrimary = Color(0xFFFF6B00),       // Brand orange
                textOnPrimary = Color.White
            )
        )
    )
}
```

### Dark Mode

Force dark mode via the `Auth0Theme` composable's `darkTheme` parameter, or apply the dark color scheme explicitly:

```kotlin
// Option 1: Force dark mode via Auth0Theme
@Composable
fun MFASettingsScreen() {
    Auth0Theme(darkTheme = true) {
        AuthenticatorSettingsComponent()
    }
}

// Option 2: Explicit dark color scheme
@Composable
fun MFASettingsScreen() {
    AuthenticatorSettingsComponent(
        themeConfiguration = Auth0ThemeConfiguration(
            color = Auth0Color.dark()
        )
    )
}
```

### Custom Shapes

Customize corner radii across all components:

```kotlin
@Composable
fun MFASettingsScreen() {
    AuthenticatorSettingsComponent(
        themeConfiguration = Auth0ThemeConfiguration(
            shapes = Auth0Shapes(
                none = RoundedCornerShape(0.dp),
                extraSmall = RoundedCornerShape(8.dp),
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(18.dp),
                large = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(32.dp),
                full = RoundedCornerShape(100.dp)
            )
        )
    )
}
```

### Full Customization

Combine colors, typography, and shapes for complete brand control:

```kotlin
@Composable
fun MFASettingsScreen() {
    AuthenticatorSettingsComponent(
        themeConfiguration = Auth0ThemeConfiguration(
            color = Auth0Color.light().copy(
                backgroundPrimary = Color(0xFF0066CC),
                textOnPrimary = Color.White,
                backgroundLayerBase = Color(0xFFF5F5F5),
                backgroundLayerMedium = Color.White,
                textBold = Color(0xFF1F1F1F),
                textDefault = Color(0xFF636363),
                backgroundError = Color(0xFFFF4444),
                backgroundSuccess = Color(0xFF00CC66),
                borderDefault = Color(0xFFE0E0E0)
            ),
            typography = Auth0Typography.default().copy(
                displayMedium = TextStyle(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                ),
                body = TextStyle(
                    fontSize = 18.sp
                )
            ),
            shapes = Auth0Shapes(
                none = RoundedCornerShape(0.dp),
                extraSmall = RoundedCornerShape(4.dp),
                small = RoundedCornerShape(8.dp),
                medium = RoundedCornerShape(12.dp),
                large = RoundedCornerShape(16.dp),
                extraLarge = RoundedCornerShape(24.dp),
                full = RoundedCornerShape(100.dp)
            )
        )
    )
}
```

### Accessing Theme Tokens in Custom Composables

Use `Auth0Theme.colors`, `Auth0Theme.typography`, `Auth0Theme.shapes`, `Auth0Theme.dimensions`, and `Auth0Theme.sizes` to read theme tokens inside any composable wrapped by `Auth0Theme`:

```kotlin
@Composable
fun CustomAuthCard() {
    Card(
        shape = Auth0Theme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = Auth0Theme.colors.backgroundLayerMedium
        )
    ) {
        Column(modifier = Modifier.padding(Auth0Theme.dimensions.spacingMd)) {
            Text(
                text = "Authenticator",
                style = Auth0Theme.typography.title,
                color = Auth0Theme.colors.textBold
            )
            Text(
                text = "Enabled",
                style = Auth0Theme.typography.bodySmall,
                color = Auth0Theme.colors.textDefault
            )
        }
    }
}
```

### Using Auth0Theme Directly

Wrap custom composables with `Auth0Theme` to provide theme tokens without using `AuthenticatorSettingsComponent`:

```kotlin
@Composable
fun BrandedScreen() {
    Auth0Theme(
        configuration = Auth0ThemeConfiguration(
            color = Auth0Color.light().copy(
                backgroundPrimary = Color(0xFFFF6B00)
            )
        )
    ) {
        // All descendants can access Auth0Theme.colors, Auth0Theme.typography, etc.
        CustomAuthCard()
    }
}
```

### Dynamic Theme Switching

Hold the theme configuration in state to switch themes at runtime:

```kotlin
@Composable
fun MFASettingsScreen() {
    var isDarkMode by remember { mutableStateOf(false) }

    val themeConfig = Auth0ThemeConfiguration(
        color = if (isDarkMode) Auth0Color.dark() else Auth0Color.light()
    )

    Column {
        Switch(
            checked = isDarkMode,
            onCheckedChange = { isDarkMode = it }
        )
        AuthenticatorSettingsComponent(themeConfiguration = themeConfig)
    }
}
```

## Embedded Login

> **Note:** Embedded Login is in beta. It uses the Auth0.Android pre-release named at the top of this guide, which replaces the earlier Auth0.Android 3.x dependency. Your tenant must have Embedded Login enabled for your application, with Email OTP, and optionally Phone (SMS) OTP with a phone provider, a password or a username on the connection you pass in.

### Display the Embedded Login Screen

`EmbeddedLoginScreen` runs the full native sign-in flow inside your app: the first method the tenant lists (an email, a phone number or a username, with a button for each other method), then the one-time code or the password, then multi-factor authentication when the tenant's policy asks for more. It signs in with the `Auth0` account you passed to `Auth0UniversalComponents.initialize(...)`, so initialize the library first. The library stores nothing: when the user is signed in it hands the credentials to `onAuthenticated`, once, and your app keeps them where it keeps its session:

```kotlin
@Composable
fun LoginScreen(
    credentialsManager: CredentialsManager,
    onSignedIn: () -> Unit,
    onSaveFailed: () -> Unit,
    onBack: () -> Unit
) {
    EmbeddedLoginScreen(
        connection = "Username-Password-Authentication",
        onAuthenticated = { credentials ->
            try {
                credentialsManager.saveCredentials(credentials)
                onSignedIn()
            } catch (e: CredentialsManagerException) {
                onSaveFailed()
            }
        },
        onExit = onBack
    )
}
```

Saving can fail, and the library doesn't catch what `onAuthenticated` throws, so handle it there, as above.

On code or password entry, Back returns to the entry it came from, and a method opened from the first screen returns to the first screen; during MFA, Back works as described below. Anywhere else, Back calls `onExit`. To style the screens, pass `themeConfiguration` as you would to the other components (see [Theme Customization](#theme-customization)).

### Customize the Entry Screen

The first screen of `EmbeddedLoginScreen` and `EmbeddedSignupScreen` is built from pieces you can set: a logo, a title, the field with Continue, the link to the other flow ("Sign up" or "Log in"), and the other ways to continue. Set them with `entry`:

```kotlin
EmbeddedLoginScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> /* … */ },
    onExit = onBack,
    entry = EmbeddedEntryConfiguration(
        logo = EmbeddedEntryLogo.Custom {
            Image(
                painter = painterResource(R.drawable.brand_logo),
                contentDescription = "Acme",
                modifier = Modifier.height(48.dp)
            )
        },
        messages = EmbeddedEntryMessages(loginOrSignUpTitle = "Welcome to Acme", signUpAction = "Join")
    )
)
```

A part you leave out keeps its default. Build the `EmbeddedEntryConfiguration` once, with `remember` or as a constant, rather than inline on every recomposition: a new object each time redraws every screen that reads it. `EmbeddedEntryMessages` also takes `loginTitle`, for a login that doesn't offer sign-up, and the other words of the two links; each default is a string resource named `embedded_entry_*`, so you can override it by declaring a string with the same name.

**The logo comes from the theme.** Out of the box the entry screen shows the Auth0 logo. To show yours on the entry screens, set it once in the theme's brand, together with the description a screen reader reads:

```kotlin
EmbeddedLoginScreen(
    …
    themeConfiguration = Auth0ThemeConfiguration(
        brand = Auth0Brand(logo = R.drawable.acme_logo, logoDescription = "Acme")
    )
)
```

Your logo is drawn as it is, so use a vector or bitmap drawable. Without a `logoDescription`, a screen reader skips your logo: it names only Auth0's own. To tint it, pass `logoTint`. `EmbeddedEntryLogo.Custom { … }` replaces the logo on one screen, and `EmbeddedEntryLogo.Hidden` takes it off. The color of the "Sign up" and "Log in" links is the theme's `foregroundLinkPrimary`; set it for one screen with `EmbeddedEntryConfiguration(linkColor = …)`.

To place the pieces yourself, give a layout. It gets each piece as a composable, or `null` when there is none (no logo, no sign-up link, or no other methods):

```kotlin
val layout = EmbeddedEntryLayout { parts ->
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically)
    ) {
        parts.logo?.invoke()           // at the start, instead of centered above the title
        parts.title()
        parts.form()                   // the field and Continue stay together
        parts.accountLink?.invoke()
        parts.alternatives?.invoke()
    }
}

EmbeddedLoginScreen(…, entry = EmbeddedEntryConfiguration(layout = layout))
```

`EmbeddedEntryLayout.Centered` (the default) puts the block in the middle of the screen, and `EmbeddedEntryLayout.Top` starts it at the top.

To keep the login to signing in, pass `signup = EmbeddedLoginSignup.Hidden`: the first screen then has no sign-up link, and the login tells the server nothing about sign-up.

**The first screen no longer opens the keyboard by itself.** On the first screen of `EmbeddedLoginScreen` and `EmbeddedSignupScreen` (the email, phone number or username field), the user taps the field to start typing. A screen opened with **Continue with …** still focuses its field at once.

**Upgrading from an earlier version.** Without any change of yours, the first screen of `EmbeddedLoginScreen` now shows the Auth0 logo and centres its content, and when the tenant offers sign-up it links to it under the title "Log in or sign up". Your `loginTitle` is used only when sign-up isn't offered, and a layout of your own must draw `accountLink` to show the link its title mentions. The login also tells the server it can handle sign-up. To turn these off, pass `signup = EmbeddedLoginSignup.Hidden` (no link, no such title, nothing said about sign-up), `EmbeddedEntryLogo.Hidden` (no logo) and `EmbeddedEntryLayout.Top` (content from the top).

### Sign up with an Email

`EmbeddedSignupScreen` creates a new account: the user enters their email, confirms it with a one-time code, and the account is created. It signs up with the `Auth0` account you passed to `Auth0UniversalComponents.initialize(...)`, and hands the credentials to `onAuthenticated` once, as `EmbeddedLoginScreen` does:

```kotlin
@Composable
fun CreateAccountScreen(
    credentialsManager: CredentialsManager,
    onSignedIn: () -> Unit,
    onSaveFailed: () -> Unit,
    onBack: () -> Unit
) {
    EmbeddedSignupScreen(
        connection = "Username-Password-Authentication",
        onAuthenticated = { credentials ->
            try {
                credentialsManager.saveCredentials(credentials)
                onSignedIn()
            } catch (e: CredentialsManagerException) {
                onSaveFailed()
            }
        },
        onExit = onBack
    )
}
```

- `EmbeddedLoginScreen` already links to this flow when the tenant offers sign-up, so a button of your own is only needed to start sign-up from somewhere else.
- The server decides what it asks for. A connection that requires something this screen can't ask for, such as a username, shows "Sign-up isn't available". A passkey is left out unless you turn it on (see [Sign up with a Passkey](#sign-up-with-a-passkey)): until then an optional one isn't offered and the account is created without it, and a connection that requires one shows "Sign-up isn't available".
- If the email already has an account, the server signs that user in, and `onAuthenticated` is called the same way.
- A wrong code stays on the code screen. Too many wrong codes, or too many codes requested, end the sign-up with **Start over**.
- A lost connection shows **Try again**, which sends the same step again. A server error (5xx) ends the sign-up with **Start over**, at any step: the server drops the sign-up when it fails, so the same step would find none.
- Back calls `onExit` from the first screen, and from the loading, error and success screens.
- When your app takes the sign-up screen away while the account is being created after a verified code, the sign-up starts over the next time it opens: the request may still have created the account, and signing up again with the same email or phone number signs that user in.

### Sign up with a Phone Number

The same `EmbeddedSignupScreen` signs a user up with a phone number when the connection requires one: nothing changes in your code. The user picks a country and enters the number. The code goes by text message or by voice call, whichever the tenant's phone provider and settings allow. When both are available, the screen asks "Choose how to get your code": **Text message** or **Voice call**, and **Continue** sends it. When only one is, the code is sent at once, that way. The code screen shows the number as the server masked it, with **Edit**, and **Resend Code** once the wait is over, which sends it the same way again.

- A connection that requires a phone number and allows an email shows both: see [Sign up with an Email and a Phone Number](#sign-up-with-an-email-and-a-phone-number).
- A code that timed out stays on the screen with "The code expired. Send a new one to continue." and **Resend Code** comes on at once. A new code starts the sign-up again for the same number, so the user doesn't type it again.
- A number the server rejects stays on the entry screen with "Please enter a valid phone number."

### Sign up with an Email and a Phone Number

When the connection asks for an email and a phone number, the same `EmbeddedSignupScreen` starts on one form with a field for each, **Email** above **Phone number**. Nothing changes in your code. A required field is marked `*` and an optional one "(Optional)". **Continue** is on once every required field is filled in correctly and every optional field is empty or correct, and a field that holds something wrong says so when the user leaves it. An optional field left empty is left out. Once the user fills it in, it is treated like a required one: its code is asked for, and there is no way to go on without it.

- The codes are sent one at a time, the required identifier first. When its code is verified, the next one is sent without a tap (a phone that takes text and voice first asks "Choose how to get your code"), and the account is created once the last one is verified.
- A verified identifier stays on the form as a read-only field under its own label, and is never sent again. A screen reader says it is verified.
- **Edit**, and Back, on a code screen return to the form with what was typed. When the value being verified is unchanged, **Continue** returns to its code screen without sending a new code, which would cancel the one already sent.
- A phone's code that timed out, after another identifier was verified, ends the sign-up with **Start over**: a new code would start the sign-up again and lose the verified one.
- When a code is verified and another screen comes next (the screen that asks how to get the other identifier's code, its code screen, an entry screen the server asks for, or the password screen), a toast at the top says "Email verified" (or "Phone number verified") over it. There is none when the code creates the account at once, or when the form comes back to fix a value. To change the words, declare strings with the names `embedded_signup_toast_email_verified` and `embedded_signup_toast_phone_verified`.
- The form shows `entry.messages.signUpTitle` ("Create your account") as a plain title, with no logo and no "Log in" link, so a custom `entry.layout` doesn't apply to it.

**Upgrading from an earlier version.** A connection that requires two identifiers used to show "Sign-up isn't available" and now signs users up. A connection with a required identifier and an optional one used to ask for the required one only, and now shows the form with both fields. The sign-up code screens now read "Verify your email" or "Verify your phone number", with the field "Email verification code" or "Phone verification code", instead of the login's words. To change them, declare strings with the names `embedded_signup_code_title_email`, `embedded_signup_code_title_phone`, `embedded_signup_code_label_email` and `embedded_signup_code_label_phone`; a string you declared as `embedded_login_code_title` or `embedded_login_code_label` no longer applies to sign-up.

### Sign up with a Password

When the connection collects a password at sign-up, the same `EmbeddedSignupScreen` asks for one after the email or phone number is verified, on a "Create a password" screen for that email or number. Nothing changes in your code. Whether the password is required or optional is set on the connection.

- The screen lists the rules the server sends ("At least 8 characters", "A lowercase letter", "A number" …), each ticked as the user types; a screen reader says "All requirements met" once the last one is. **Create account** is on once every rule is met. The server checks its whole password policy, so a password that meets these rules can still be refused: it then stays in the field with "This password isn't allowed. Choose a different one.", and the user can change it and try again.
- When the password is optional, the field reads "Password (Optional)" and **Continue without password** creates the account without one. When the server then says the account needs one, the password becomes required, with "A password is required to create your account."
- The password comes once every email or phone number the user entered is verified: with an optional phone number left empty, right after the email.
- The password screen opens with a toast that says "Email verified" (or "Phone number verified") for the code just verified.
- Back returns to the entry screen (or to the form, with two identifiers) with what was typed; the password is dropped. **Continue** with nothing changed returns to the password screen without sending anything. Another email or phone number starts a new sign-up for it, since the code of the verified one is used up.
- A lost connection while the account is created shows **Try again**, which sends the same request again, with the same password.
- A connection that takes no password after all gets the account request once more without it.
- A password found in a data breach ([Breached Password Detection](https://auth0.com/docs/secure/attack-protection/breached-password-detection)) ends the sign-up with "This password appeared in a data breach and can't be used. Start again and choose a different one."
- What is typed is kept through a rotation, in memory only: it is never saved, and it is dropped once the account is created, or the sign-up ends or is left. Only the lost-connection error screen keeps it, so its **Try again** can send the same request.

**Upgrading from an earlier version.** A connection that requires a password used to fail at the end of the sign-up with "We couldn't finish creating your account", and now asks for the password.

### Sign up with a Passkey

A sign-up can end with a passkey. It is off by default, for the reason passkey sign-in is: a passkey only works once your app is set up for it. The setup is the one under **Setup** in [Sign in with a Passkey](#sign-in-with-a-passkey). Once it is, turn it on in `EmbeddedSignupScreen`, or in `EmbeddedLoginScreen` for the sign-up its link opens:

```kotlin
EmbeddedSignupScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> /* store them */ },
    onExit = { /* close the screen */ },
    passkey = EmbeddedLoginPasskey.Offered,
)
```

When the connection offers a passkey (it needs passkeys enabled on the connection and a custom domain: see **Setup** in [Sign in with a Passkey](#sign-in-with-a-passkey)), a **Create a passkey** screen follows the last code, for the email or phone number just verified. With `EmbeddedLoginPasskey.Hidden`, the default, nothing about passkeys is shown or told to the server, and the account is created with a password or none, as before. Changing it starts the sign-up again.

- **Create a passkey** opens the system sheet (Google Password Manager, or another provider the user has). The passkey the user creates creates the account, and the credentials go to `onAuthenticated`, once, as for a password. The button spins from the tap until the account exists, and the other action is off meanwhile.
- **Continue without a passkey** creates the account with no credential.
- **A connection that collects a password** asks for it first. **Create account** there creates the account with the password only, and **Continue without password** leads to the passkey screen. A required password has no passkey after it: the passkey doesn't replace it.
- Back returns to the password screen when the user came from it, as it was left. Otherwise it returns to the entry (or to the form, with two identifiers) with what was typed. **Continue** with nothing changed returns to the passkey screen without sending anything. Another email or phone number starts a new sign-up for it, since the code of the verified one is used up. Back waits while the sheet is open or a request is on its way.
- The "Email verified" (or "Phone number verified") toast shows over the passkey screen, as over the password screen.
- **A passkey that is required.** With `Offered`, a connection that requires a passkey has no **Continue without a passkey**, so a closed sheet shows "We couldn't create your passkey. Please try again." A passkey the server refuses and doesn't offer again, a lost connection, or a device that can't create one then end the sign-up with "We couldn't finish creating your account" and **Start over**. With `Hidden` it shows "Sign-up isn't available".

**When something goes wrong**

- **Closing the sheet,** or a sheet that couldn't open, shows "We couldn't create your passkey. Try again or continue without one." above the button, which then reads **Try again** and opens the sheet again with the same offer.
- **A device that can't create a passkey** (no credential provider on it) shows "We couldn't create your passkey. Please continue without one." and leaves only **Continue without a passkey**: trying again can't help.
- **A passkey the server refuses** shows the first words when the server made a new offer, which **Try again** answers, and the second when it made none. After the third refused passkey no new one is offered either, so a refusal that keeps coming (usually the app's passkey setup) doesn't leave a passkey behind on every try. A sheet the user closes is never counted.
- **A lost connection** while the passkey is sent ends the sign-up with "We couldn't finish creating your account" and **Start over**. The request may have reached the server, so the account may already exist, with that passkey, and there is no telling: the library can't go on without a passkey either, as the SDK may have no session left. Signing up again with the same email or phone number signs that user in.
- **A server that wants a password after all,** after the passkey or after **Continue without a passkey**, shows the password screen, required, with "A password is required to create your account."
- **A tenant that wants more** after the account than a text-message code to set up (an authenticator app, say) ends the sign-up with "We couldn't finish creating your account", as it does after a password; a phone to be texted is [set up](#set-up-a-text-message-code-at-the-end-of-sign-up) instead. Any other answer that ends it (denied, expired) goes full screen with **Start over**.
- **A lost connection on Continue without a passkey** goes full screen, and **Try again** creates the account.
- **Turning the phone while the sheet is open** closes it, and the screen is as it was, with no message: **Create a passkey** opens the sheet again. Leaving the screen while the sheet is open sends nothing. Leaving it while the passkey is sent drops the answer: the request may still have created the account, and signing up again with the same email or phone number signs that user in. Either way the next visit starts a new sign-up.
- **Passkeys the server didn't take** stay with the user's credential provider, since this library can't remove them yet: the passkey a server refused, one for each **Try again** after a refusal, and one made while the sign-up was left or the connection was lost (that one may belong to an account that exists, so it is not to be deleted blindly). They can pile up there, and the user can delete the ones for your app's domain in the provider's settings (Google Password Manager lists them under Passkeys).

### Say "Account created" on Your Next Screen

The sign-up ends on your app's screen, so the library can't say the account was created there. Pass `onAccountCreated` to `EmbeddedSignupScreen` (or to `EmbeddedLoginScreen`, for an account created from its "Sign up" link) and [show the toast yourself](#toast). It is called on the main thread, once, right after `onAuthenticated` returned with the credentials, and only for a new account: not for a sign-in, not when the server signed an existing account in, and not when `onAuthenticated` threw.

Keep the message above both screens, and show it with `Auth0ToastHost` on the screen the user lands on. A message set before that screen is on show appears as soon as its host is composed:

```kotlin
@Composable
fun App(credentialsManager: CredentialsManager) {
    val navController = rememberNavController()
    var toast by remember { mutableStateOf<Auth0ToastMessage?>(null) }

    NavHost(navController, startDestination = "signup") {
        composable("signup") {
            EmbeddedSignupScreen(
                connection = "Username-Password-Authentication",
                onAuthenticated = { credentials ->
                    credentialsManager.saveCredentials(credentials)
                    navController.navigate("home") { popUpTo("signup") { inclusive = true } }
                },
                onExit = { navController.popBackStack() },
                onAccountCreated = { toast = Auth0ToastMessage("Account created") },
            )
        }
        composable("home") {
            // Gone with the screen it was shown on, so a later sign-in does not show it again.
            DisposableEffect(Unit) { onDispose { toast = null } }
            Box(Modifier.fillMaxSize()) {
                HomeScreen()
                Auth0ToastHost(
                    message = toast,
                    onDismiss = { gone -> if (toast == gone) toast = null },
                )
            }
        }
    }
}
```

- `onAccountCreated` is the last parameter, so a lambda written after the closing parenthesis is this one.
- With `signup = EmbeddedLoginSignup.Hidden` the login never calls it.
- It applies to every way an account is created: one identifier or two.
- If your `onAuthenticated` throws, the exception is yours to handle and `onAccountCreated` isn't called.

### Set up a text-message code at the end of sign-up

When the tenant's MFA policy asks for a second factor and the new account has none, the account is created and the sign-up goes on to set one up before it signs the user in. Nothing is turned on in your app: the server decides, and the sign-in's own steps never set anything up. It works in `EmbeddedSignupScreen`, and in `EmbeddedLoginScreen` for the account its "Sign up" link creates. The tenant needs Embedded Login enabled for your application with setting up a second factor through it allowed (ask Auth0 support to turn it on), text messages to a phone allowed as a factor, an MFA policy of **Always**, and `5.0.0-beta.6`.

The sign-up screens give way to the list of what can be set up, and the rest happens in one bottom sheet over it:

1. **The list** names what the server lets the account set up, even when it is one thing. Tap **Set up**.
2. **The number.** The user picks a country and types the number, which is checked on the device before anything is sent. The server texts a code to it.
3. **The code.** The user types the six digits, or taps **Edit** to change the number. **Resend code** opens after 60 seconds. While a code is being checked or sent again, the sheet can't be closed, so a second text can't start from the list.
4. **The recovery code.** The server then gives a recovery code, which is shown once, with a copy button. The user ticks **I have saved this recovery code** and taps **Continue**, which signs them in. This sheet can't be closed: no close button, swipe, tap outside or Back, and it is kept out of screenshots and the recent-apps preview. A lost connection on **Continue**, or a server that could not answer it, keeps the code on show with a line saying which, to tap again. The same two before the code came keep the sheet too, with that line ("No connection", or "Something went wrong") and **Try again**, which asks for the code again. The account and the phone exist by then, so ending would leave the user with no way to finish; any other failure, a session that has ended say, ends the sign-up on its error screen.

The sheet then slides away, the sign-up shows its success screen, and your `onAuthenticated` gets the credentials, once, followed by `onAccountCreated`, as for any new account. A user who already had an account with no second factor, and who signs up again with the same email, sets one up the same way after the code, and is signed in: `onAccountCreated` is not called for them. Back on the list, and **Start over** on an error screen, leave the sign-up: the account exists, so there is no form to return to. The Back arrow is dimmed while a request is on its way and on the recovery code, where Back does nothing.

**A set-up left half-way is not picked up again.** The sign-in's own steps never set a factor up, so a user who leaves the set-up (**Back** on the list, the app closed, an error that ended it) cannot finish it from the sign-in: where the tenant's policy asks for a factor that the library cannot set up there, the sign-in ends as `MfaError.NoEligibleFactors`, which `onMfaError` receives. Signing up again with the same email goes through the set-up again only while the account still has no second factor. Handle `onMfaError` for a user who ends up there.

To change the words or draw a step yourself, pass `mfa` to `EmbeddedSignupScreen` (or to `EmbeddedLoginScreen`). The same [`MfaConfiguration`](#multi-factor-authentication) as for sign-in is used: `phoneEnrollment`, `phoneEnrollmentCode` and `recoveryCodeEnrollment` replace the three steps, and the words are under `phoneEnrollment` and `recoveryCodeChallenge`. A headless configuration is drawn as the standard screens here, with your words and screens kept.

```kotlin
EmbeddedSignupScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> credentialsManager.saveCredentials(credentials) },
    onExit = { navController.popBackStack() },
    mfa = MfaConfiguration(
        messages = MfaMessages {
            phoneEnrollment {
                number { title = "Add your phone" }
            }
        },
    ),
)
```

### Sign in with a Phone Number

When the connection offers a phone number, `EmbeddedLoginScreen` signs users in with a code sent to their phone by text message, or read out in a voice call. Nothing changes in your code: the screens follow what the tenant offers.

- **Email and phone both offered:** the first screen asks for whichever the tenant lists first. A **Continue with Phone** (or **Continue with Email**) button under **OR** opens the other method's own screen, and Back returns to the first one.
- **Only phone offered:** it is the first screen, and Back calls `onExit`.
- **The phone field** starts on the country the device is set to (the United States if the list has none like it), with a picker for the rest. The country the user picks is kept when they come back with **Edit** or **Try again**. The number is sent in international form, for example `+14233530900`.
- **Text and voice:** the code is sent by text message or by a voice call, whichever the tenant's phone provider and settings allow. When both are available, **Choose how to get your code** shows **Text message** and **Voice call**, and **Continue** sends the code the way chosen; nothing is sent before that. A password the server also offers stays under **Continue**, as **Continue with a password**. When only one is available, the code is sent at once, that way.
- **The code screen** shows the number the way the server hides it ("From ***-***-**0128" for a text, "Calling ***-***-**0128" for a call), or the number the user typed if the server shows none. **Edit** and Back go one step back: to the choice when the user was asked how to get the code, otherwise to the number, which can then be changed. **Resend Code** (**Call again** after a call) sends the new code the same way.
- **A number the server can't send a code to** shows "We couldn't send your code. Please confirm the phone number is correct and try again." under the field.

A phone number can also sign in with a password: see [Sign in with a Password](#sign-in-with-a-password).

### Sign in with a Username

When the connection offers a username, `EmbeddedLoginScreen` signs users in with their username and a password. Nothing changes in your code: the screens follow what the tenant offers, and the connection you pass in needs a username and a password enabled on it.

- **Username and other methods offered:** the first screen asks for whichever the tenant lists first. A **Continue with Username** button under **OR** opens the username screen, and Back returns to the first one.
- **Only username offered:** it is the first screen, and Back calls `onExit`.
- **After the username,** the password screen follows at once: a username has no code to send. **Edit** returns to the username screen.
- **A wrong password, or a username that doesn't exist,** shows the same words ("Incorrect username or password. Please try again."), so the screen never tells an account that exists from one that doesn't. Too many attempts, a second factor and a password found in a data breach behave as for an email: see [Sign in with a Password](#sign-in-with-a-password).

### Sign in with a Password

`EmbeddedLoginScreen` also signs users in with a password. Nothing changes in your code: the screens follow what the tenant offers on the connection you pass in.

- **The first screen** asks for the first method the tenant lists: an email, a phone number or a username. Every other method is a button under **OR**, in the tenant's order (**Continue with Email**, **Continue with Phone**, **Continue with Username**). It opens that method's own screen, and Back returns to the first screen.
- **A username** goes straight to the password screen: see [Sign in with a Username](#sign-in-with-a-username).
- **An email or a phone number** is sent to the server first. Then whichever the server lists first, a code or a password, leads (unless you pass `preference`, below):
  - **A code first:** it is sent at once, and the code screen shows **Continue with a password** under **Resend**.
  - **A password first:** nothing is sent, and the password screen shows **Email me a code** under **Continue**. For a phone number it says how the code will go, the first way the server lists: **Text me a code** or **Call me with a code**. It sends at once, with no choice to make.

**The password screen**

- It shows who is signing in, with **Edit** to change it.
- The password is hidden as it is typed. An eye button shows it, and it is hidden again when a request starts or the app is paused.
- While the password is readable, the Activity's window is kept out of screenshots, screen recordings and the recent-apps preview (`FLAG_SECURE`). A Dialog or bottom sheet that holds the login has a window of its own, so set the flag there yourself.
- The password is sent as typed, with nothing trimmed. It stays in the field, hidden, while it is being checked, and the field is emptied when the server rejects it.
- A rotation keeps what was typed. It is held in memory only, never in the saved instance state, so it is gone if Android ends the app.
- Asking for a code from this screen waits as long as **Resend** does, counted from the last code sent to the same person, even if they went back and came forward again. The button counts down: "Email me a code in 42s".

**When something goes wrong**

- **A wrong password** stays on the screen, with a message under the field, and the next try uses the same sign-in. A username the server has no password step for shows the same words ("Incorrect username or password. Please try again."), so the screen never tells an account that exists from one that doesn't.
- **A username the server refuses** shows the server's own words on an error screen. **Try again** returns to the username screen.
- **Too many attempts** stays on the same screen, with "Too many attempts. Please try again later." under the field. The next try opens a new sign-in quietly. If the new sign-in no longer offers a password, an email or a phone number returns to its screen with "A password isn't available for this account. Please use a code instead.", and a username reads as a wrong password.
- **A password found in a data breach** shows a screen with its own message. **Try again** returns to the password screen.
- **A second factor** after the password moves into MFA in place, as after a code. **Start over** returns to the first screen.

**To choose instead of following the server,** pass `preference`. `EmbeddedLoginPreference.Server` (the default) follows the server's order. `Code` always leads with the code and `Password` with the password, when the server offers both for an email or a phone number. The other is still one tap away. Nothing changes when only one of the two is offered, for a username (password only). Changing `preference` starts the sign-in again.

```kotlin
EmbeddedLoginScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> /* save them */ },
    onExit = onBack,
    preference = EmbeddedLoginPreference.Password
)
```

Not included: **Forgot password**, and password-manager autofill.

### Sign in with a Passkey

Passkey sign-in is off by default, since a passkey only works once your app is set up for it (see **Setup** below). Once it is, turn it on:

```kotlin
EmbeddedLoginScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> /* store them */ },
    onExit = { /* close the screen */ },
    passkey = EmbeddedLoginPasskey.Offered,
)
```

When the connection offers passkeys, `EmbeddedLoginScreen` then adds **Continue with passkey** as the first button under **OR** on the first screen, above the other ways in. With `EmbeddedLoginPasskey.Hidden`, the default, there is no button and the login tells the server nothing about passkeys. Changing it starts the sign-in again. The same setting also lets a sign-up end with a passkey: see [Sign up with a Passkey](#sign-up-with-a-passkey).


- **The passkey says who the user is,** so nothing is typed first. A tap opens the system passkey sheet with the challenge the server offered. The passkey the user picks signs them in, or moves into MFA when the tenant asks for a second factor. Back from MFA shows the first screen again, with the email, phone number or username typed before, if any.
- **Closing the sheet** changes nothing: the first screen is as it was, an error already on it included. So does a dismissed fingerprint or face prompt that the device reports as "not allowed". The next tap uses the same challenge.
- **Turning the phone** while the challenge is on its way changes nothing: the sheet opens afterwards, with the screen the user is on. Turning it while the sheet is open cancels that sign-in, and the first screen comes back as it was.
- **No passkey on the device** shows "We couldn't find a passkey on this device. Log in another way." under the button.
- **A device that can't do passkeys** (no credential provider, or passkeys not supported) loses the passkey button, and "Passkeys aren't available on this device. Log in another way." shows under the field. Trying again can't help there, so the button stays away for as long as this sign-in lasts, rotations included. It comes back only with a new sign-in: when the Activity or navigation destination that holds `EmbeddedLoginScreen` is finished and opened again, or when its connection, preference or sign-up setting changes.
- **A passkey that fails,** on the device or on the server, shows "We couldn't log you in with your passkey. Try again or log in another way." under the button. The next tap uses the server's new challenge, or opens a new sign-in when there is none. An email, phone number or username typed instead opens a new sign-in.
- **A lost connection** shows "Check your connection and try again." under the button. The next tap gets a new challenge.
- **Too many attempts** shows under the field, and goes once the user types.
- **A tenant that stops offering passkeys** between the first screen and a tap removes the button, and "Passkey sign-in isn't available right now. Please log in another way." shows under the field.
- **Other failures** (the server refused or ended the sign-in) go full screen, and **Try again** starts over: it loads what the tenant offers again.

**Setup**

- Enable passkeys on the connection, and use a [custom domain](https://auth0.com/docs/customize/custom-domains): without one, the server doesn't offer passkeys.
- On the Auth0 application, set your app's **App Package Name** and the **SHA-256 certificate fingerprints** of the key that signs the build (the debug key for a debug build). Without them the system sheet fails with "RP ID cannot be validated", or the server rejects the passkey.
- The users sign in with a passkey that stores who they are (a discoverable passkey). One that doesn't is rejected.
- For an app on Google Play, register the SHA-256 fingerprint of the **Play App Signing** key (Play Console, App integrity), not only the upload key's. Otherwise passkeys work in a debug build and fail only in production.
- The system checks the app against `/.well-known/assetlinks.json`, which Auth0 serves on the custom domain. "RP ID cannot be validated" means that check failed.
- A passkey that is rejected every time usually means the package name or a fingerprint is wrong. The log then holds a warning that says so.
- Users get a passkey first by adding one while signed in: see [PasskeyConfiguration](#passkeyconfiguration) for how this library manages them.
- The sheet comes from Credential Manager, which Universal Components already depends on. To use your own `CredentialManager`, pass it in [`PasskeyConfiguration`](#passkeyconfiguration).

### Multi-Factor Authentication

When the tenant's MFA policy asks for more than the first code or password, `EmbeddedLoginScreen` moves into MFA in place. Nothing extra is needed in your app. MFA can use a push notification, a code sent to a phone (by text message or voice call) or to an email address, the code from an authenticator app, or a recovery code. With several factors, the user picks one from a list first, and the recovery code is listed last. Other factors aren't supported in this flow yet.

- **Approved, or the code is right:** the credentials go to `onAuthenticated`. If the policy asks for another factor, the list comes back headed **One more step**. There is no limit on the number of steps.
- **A phone code screen** says where the code went by the end of the number: **Sent to the phone number ending in 900** for a text and **Calling your phone number ending in 900** for a call. The digits are the last ones the server shows (up to four). If it shows none, the screen says **We texted a code to your phone.** or **We’re calling your phone with a code.**
- **To reword those lines,** use `phoneChallenge { description = … }` and `descriptionVoice`, which still receive the number as the server hides it. Or declare the strings `auth0_mfa_phone_challenge_description_ending_in` and `auth0_mfa_phone_challenge_description_voice_ending_in`, where `%1$s` is those digits. They replace `auth0_mfa_phone_challenge_description` and `_voice`, whose `%1$s` was the masked number. The factor list is unchanged.
- **A wrong code** (phone, email or authenticator app) stays on the screen, with a message under the boxes, so the user can type another. **Resend** opens 60 seconds after each send. The authenticator app has nothing to send, so its screen opens at once and has no **Resend**.
- **An expired code** (phone or email), when the server offers another, stays on the screen with "Your code has expired. Resend another code and try again." **Verify** waits, and **Resend** opens at once.
- **A dropped connection while a code is checked** (phone, email or authenticator app) keeps the screen, with a "No connection" line under the boxes. The same code can be sent again. The server may already have received it, so the second try can be refused as wrong. The line goes away when the user edits the code.
- **A resend that gets no answer, or is refused as too many,** keeps the code on the screen, with "No connection" or "Too many attempts" under the boxes. **Resend** opens again after the usual wait.
- **A recovery code:** its screen opens at once, with an empty field that hides what is typed (an eye shows it). Nothing is sent until the user taps **Continue** (or Done on the keyboard). Before it is sent, invisible characters that come with pasted text (zero-width spaces, direction marks) and the spaces around the code are removed. Case, hyphens and spaces inside the code are sent as typed. A wrong code stays on the screen with its own line, which goes away when the field changes.
- **A used recovery code is replaced.** The screen then shows the new code, with a copy button and a note to store it somewhere safe. **Continue** stays off until the user ticks **I have saved this recovery code**. Then it confirms the new code and signs in (or asks for one more factor).
- **A dropped connection while a recovery code is checked or confirmed** keeps the screen, and the same step can be tried again. Any other failure ends MFA. When a typed code is being checked, the server may already have used it up. Then the user is told it is wrong, and never sees the new one.
- **The new recovery code is the only copy.** Back and Cancel leave and start the sign-in over, and the code is lost. So is a typed code that was being checked when the user left: the check uses it up, and its answer is dropped. Back waits while the new code is being confirmed. If Android ends your app while the new code is on screen, it is lost with the sign-in.
- **The new recovery code screen is kept private.** It is kept out of screenshots, screen recordings and the recent-apps preview (`FLAG_SECURE` on the Activity's window). This also holds when your app replaced the screen or draws MFA itself. A Dialog or bottom sheet that holds the login has a window of its own, so set the flag there yourself.
- **Copying the new recovery code** marks the copy as sensitive, so the system keeps it out of the clipboard preview. The app removes it from the clipboard after two minutes, but only while the app is running. A screen you draw yourself gets neither, so copy with the same care.
- **Declined, session ended, too many attempts, a first code that could not be sent, or no connection at any other time:** a screen with its own message and **Start over**. It returns to the first screen, with what was typed kept when it is the same method.
- **Verify another way** (with several factors) returns to the list. **Back** does the same from a factor screen. From the list, Back returns to the first screen, and so does Back from a factor screen in the first step when there is only one factor. Back does nothing while a code or a push is being sent again, a typed code is being checked, or the new recovery code is being confirmed.
- **No factor this flow can run:** a **Verification method not available** screen shows, unless your app takes over with `onMfaError`.
- **Push checks right away** when the app returns to the foreground, so approving on the same phone signs in without waiting for the next check.

#### Handle MFA Errors

`onMfaError` is called once when MFA ends without signing the user in, unless the user left. It returns an `MfaErrorHandling`. The answer matters only for `NoEligibleFactors`: return `Handled` when your app takes over (the user sees a spinner instead of the error), or `NotHandled` (or set no handler) to show the screen. Every other error shows its own screen, and your answer is ignored.

A good use is falling back to Universal Login when none of the tenant's factors can run in the app:

```kotlin
EmbeddedLoginScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> /* save them */ },
    onExit = onBack,
    onMfaError = { error ->
        when (error) {
            is MfaError.NoEligibleFactors -> {
                startUniversalLogin()
                MfaErrorHandling.Handled
            }
            else -> MfaErrorHandling.NotHandled
        }
    },
)
```

If you return `Handled`, your app owns what happens next, even if what you opened ends without signing the user in: send them somewhere, or they stay on the spinner until they press Back.

**Always add an `else` branch** when you switch over `MfaError`: a later release can add cases. The cases are `TokenExpired`, `TokenInvalid`, `Rejected`, `TooManyAttempts`, `NoEligibleFactors`, `TooManyAuthenticators`, `Network` and `Unexpected(serverMessage)`. `Cancelled` and `PresentationUnavailable` are never sent to `onMfaError`. `MfaError` is an `Exception`, and its `cause` holds the SDK's own error when there is one. The cause can carry the server's words, so don't show it or send it to analytics as it is.

#### Change the words

Every word has a default string resource named `auth0_mfa_<group>_<key>`, for example `auth0_mfa_push_challenge_title`. To change a word for the whole app (and translate it), declare a string with the same name in your app. To change one place, or to build text from a value such as the device name, use `MfaMessages`. Anything you leave unset keeps its default. The groups are `authenticatorList`, `loading`, `errors`, `pushChallenge`, `phoneChallenge`, `emailChallenge`, `totpChallenge`, `recoveryCodeChallenge` and `phoneEnrollment`.

```kotlin
// Create it once with remember, so the words are not built again on every recomposition.
val mfa = remember {
    MfaConfiguration(
        messages = MfaMessages {
            pushChallenge {
                title = "Approve on your phone"
                description = { deviceName -> "We sent a request to $deviceName." }
            }
            phoneChallenge {
                resend { cooldown = { seconds -> "Send again in $seconds s" } }
            }
            emailChallenge {
                // The address as the server hides it, such as j***@example.com. When it gives none, the line
                // under the title is `descriptionUnnamed`.
                description = { address -> "We emailed a code to $address." }
            }
            totpChallenge {
                // It names no app: the user's may be any.
                description = "Open your authenticator app"
            }
            recoveryCodeChallenge {
                saveDescription = "This code works only once. Keep it for when you lose your device."
                savedConfirmation = "I have stored this code"
            }
            phoneEnrollment {
                // The line under the title of the code sheet; takes the number as the user typed it.
                code { description = { number -> "We texted a code to $number." } }
            }
            errors { rejected { title = "Sign-in denied" } }
        },
    )
}

EmbeddedLoginScreen(
    connection = "Username-Password-Authentication",
    onAuthenticated = { credentials -> /* save them */ },
    onExit = onBack,
    mfa = mfa,
)
```

#### Replace one screen

A replaced screen only draws its model and calls its actions, so the countdowns, checks and cancel keep working underneath. It receives the **model** (data and actions) and the **words**, already looked up:

```kotlin
mfa = MfaConfiguration(
    screens = MfaScreens {
        pushChallenge { model, messages ->
            Column(Modifier.fillMaxSize().padding(24.dp)) {
                Text(messages.pushChallenge.title, style = MaterialTheme.typography.headlineSmall)
                if (model.canResend) {
                    Button(onClick = { model.resend() }, enabled = model.resendAvailableIn == 0 && !model.isResending) {
                        Text(messages.pushChallenge.resend.button)
                    }
                }
                if (model.canSwitch) {
                    TextButton(onClick = { model.switchFactor() }) { Text(messages.pushChallenge.verifyAnotherWay) }
                }
                TextButton(onClick = { model.cancel() }) { Text("Cancel") }
            }
        }
    },
)
```

- **The push screen:** `canResend` says whether the server still allows another send. `resendAvailableIn` is the seconds left before it may be sent, and 0 when it can be tapped now. The flow owns that countdown, so calling `resend()` early does nothing. A replacement only has to show it (the model is published again every second while it counts down).
- **The code screens** (phone, email and authenticator app): `submit(code)` does nothing unless the code is exactly 6 digits, so your button may be on for any input. The authenticator app's model (`TotpChallengeModel`) has no destination and no resend, since nothing is sent. The three share `CodeChallengeModel`, and the two that send a code (phone and email) share `SentCodeChallengeModel`, so one screen of your own can serve them all.
- **`requestError`** is `MfaError.Network` when the last check or resend got no answer (the code is untouched, and `submit` may send it again), or `MfaError.TooManyAttempts` when a resend was refused. Show the factor's `noConnection` or `tooManyRequests` words, or `requestError?.let { messages.errors.messageFor(it) }`.
- **`isCodeExpired`** is true when the code timed out and another can be sent. `submit` does nothing until Resend brings the new one.
- **Clearing the lines:** `requestError` and `isCodeExpired` are cleared by the next request. The standard screens also hide the wrong-code, no-connection and too-many lines as soon as the user edits the code. An expired line stays, because Verify waits for a new code whatever is typed. A screen of your own can do the same.
- **The recovery code screen** (`recoveryCodeChallenge`) has one model for both of its steps. It is not a `CodeChallengeModel`, because a recovery code is text of any length, not six digits. While `newCode` is null, it takes a code through `submit(code)` (the code is cleaned before it is sent, and a blank one is ignored). When the server accepts it, `newCode` is set: show it so the user can save it, and call `confirm()` when they have, which signs them in.
- **On the recovery code step,** the standard screen holds Continue back until its "I have saved this recovery code" box is ticked, and a replacement decides that for itself. `switchFactor()` does nothing, and `cancel()` leaves, which loses the new code. `isWrongCode` and `requestError` (`MfaError.Network`, when the last request got no answer and the same step can be tried again) say what to show. The words are under `recoveryCodeChallenge`.
- **Keep `newCode` private.** It is the live recovery code: never log it, and don't print or dump the model or the step (their descriptions leave it out). The SDK client's request logging would write the typed code and the new one to the log, so keep it off in release builds.
- **Setting a phone up for texted codes** is drawn as a sheet over the list of things to set up. The list is the factor list with `header` set to `AuthenticatorListHeader.Enroll`: every row is one thing to set up, and `select(rowId)` starts it. A row to set up (`MfaFactorId.PhoneEnrollment`) always has a blank `title`: show `messages.phoneEnrollment.row` for it, and `messages.authenticatorList.setUpAction` at the end of the row. The sheet holds three steps. The number is `phoneEnrollment` (a `PhoneEnrollmentModel`): `submit(number, country)` sends the number, which is checked on the device first, and `isSending`, `error` (`PhoneEnrollmentError`) and `requestError` say what to show. The code that is texted to it is `phoneEnrollmentCode` (a `PhoneChallengeModel`, as for a sign-in code): `edit()` goes back to change the number, and `phoneNumber` is the number as the user typed it, so personal data that no description prints. On both, `switchFactor()` goes back to the list, which the sheet's close button does, and `cancel()` leaves. When the code is right and the user has no recovery code yet, the server asks for one: it is `recoveryCodeEnrollment` (a `RecoveryCodeChallengeModel` whose `newCode` is set from the start, nothing is typed), in the same sheet. That sheet can't be left: it has no close button, a swipe, a tap outside and Back do nothing, and it is kept out of screenshots and the recent-apps preview. `confirm()` tells the server the code is saved, which signs the user in, and `cancel()` leaves, losing the code. `requestError` is `MfaError.Network` when the connection dropped, and in this set-up also `MfaError.Unexpected` when the server could not answer `confirm()` or the ask for the code: the code stays on show to try again, so show a line that is not about the connection (the standard one is `recoveryCodeChallenge.requestFailed`). If the code did not come, the same step arrives with `newCode` null and `requestError` set: show that and call `retry()`, which asks for the code again (`isVerifying` while it is on its way). `retry()` does nothing anywhere else. Its words are the sign-in's `recoveryCodeChallenge` ones. A screen of your own for any of the three draws all of it, with no list behind. The words are under `phoneEnrollment`, and `authenticatorList { headers { enroll { ... } } }` for the list.

The factor list (`authenticatorList`), the phone code screen (`phoneChallenge`), the email code screen (`emailChallenge`), the authenticator app screen (`totpChallenge`), the recovery code screen (`recoveryCodeChallenge`) and the error screen (`error`) are replaced the same way. There is no screen to replace for loading. Models hold data only, and every action defaults to doing nothing, so they are easy to build for a preview or a test of your own screen. To build the words, use `ResolvedMfaMessages.from(context)`, and pass `MfaMessages { ... }` as the second argument to include your own.

#### Draw every MFA screen yourself (headless)

With `MfaPresentation.Headless`, the flow still decides everything: which factors to offer, when to check, when to give up, and when to hand the credentials to your app. It only publishes each step into a `MfaStepStream` that **you create and keep** (`remember`), and your own UI draws it over the login:

```kotlin
val stream = remember { MfaStepStream() }
val step by stream.step.collectAsStateWithLifecycle()

Box {
    EmbeddedLoginScreen(
        connection = "Username-Password-Authentication",
        onAuthenticated = { credentials -> /* save them */ },
        onExit = onBack,
        mfa = MfaConfiguration(presentation = MfaPresentation.Headless(stream)),
    )
    when (val current = step) {
        is MfaStep.Loading -> MyLoading()
        is MfaStep.AuthenticatorList -> MyList(current.model)
        is MfaStep.PhoneEnrollment -> MyPhoneNumber(current.model)
        is MfaStep.Factor -> when (val model = current.step.model) {
            is PushChallengeModel -> MyPush(model)
            is PhoneChallengeModel -> MyPhone(model)
            is EmailChallengeModel -> MyEmail(model)
            is TotpChallengeModel -> MyTotp(model)
            is RecoveryCodeChallengeModel -> MyRecoveryCode(model)
            else -> Unit
        }
        is MfaStep.Error -> MyError(current.model)
        null -> Unit
        else -> Unit
    }
}
```

- An `MfaStep` is `Loading`, `AuthenticatorList`, `PhoneEnrollment`, `Error`, or `Factor(step)` for a factor's own screen. Read `step.factor` (for example `MfaFactorId.Push`) and check `step.model` for that factor's model. New factors add no case, so keep the `else` branch.
- **Setting a phone up** is never offered through the stream: the login's own steps never set anything up, and sign-up draws its set-up with the library's screens (yours, if you replaced them), so a stream never shows it. Keep the `else` branch on a `when` over `header` all the same, as a later release may add a case.
- `stream.step` is `null` when there is nothing to draw: before MFA, after it ends, or when no factor can be used. Your overlay goes away and the login's own screen shows.
- `stream.result` is `MfaResult.SignedIn` or `MfaResult.Ended(error)` when MFA ends, and goes back to `null` when the next MFA starts.
- On the recovery code step, the login still sets `FLAG_SECURE` on the Activity's window while `RecoveryCodeChallengeModel.newCode` is not null, so your own screen is kept out of screenshots too.
- The login still draws its own background, navigation bar and Back. Only the MFA steps are yours. Every control is an action on a model, and on the error step `leave()` returns to the first screen.

Adding `onMfaError`, `mfa`, `preference`, `entry` or `signup`, and the new properties of `Auth0Color`, `Auth0Sizes` and `Auth0ThemeConfiguration`, is source-compatible. Your app must be recompiled against this version. `PhoneChallengeModel` has a new last field, `edit`, so `copy` and destructuring of it need the recompile too. `AuthenticatorListHeader` has a new case, `Enroll`: a `when` over `header` in your own list screen needs an `else` branch. The first screen also looks different without any change of yours: see [Customize the Entry Screen](#customize-the-entry-screen).

### Flow Behaviour

- **A wrong or expired code appears inline,** under the code field, and the user stays on code entry. After an expired code, **Resend** opens at once.
- **Resend opens 60 seconds after each code is sent.** Until then the button counts down.
- **Other failures go full screen,** for example network or server errors. **Try again** returns to where the failure came from: code or password entry after a failed check, and email, phone or username entry (with what was typed kept) after a request that did not go through. If the first load failed, it loads again. **Too many attempts** is the exception: it stays on the screen the user was on, with its message under the field.
- **While a request is in flight,** Back and **Edit** are ignored and repeated taps are dropped. This stops a sign-in from finishing after the user has left the screen. During MFA, Back is ignored only while a push or code is being sent again or a typed code is being checked.
- **If the connection offers no way to start** with an email, a phone number or a username, the flow shows a screen saying no sign-in methods are available. A passkey alone is not enough, as its button sits on the first screen of one of those.
- **The sign-in session lives in memory.** Rotation is safe, but if Android ends the app while the user is signing in, the flow starts again from the first screen when the app reopens.

## Toast

`Auth0Toast` is a toast: a short message (two lines at most), with an icon if its style has one, on a raised surface. `Auth0ToastHost` shows one over a screen. It is called inside a `Box` that fills the screen, last, so it covers the box without making it bigger. By default it sits at the top, below the status bar, over the content, and one shows at a time: a new message replaces the current one.

```kotlin
@Composable
fun ProfileScreen() {
    var toast by remember { mutableStateOf<Auth0ToastMessage?>(null) }

    Box(Modifier.fillMaxSize()) {
        Button(onClick = { toast = Auth0ToastMessage("Phone number verified") }) { Text("Verify phone") }

        Auth0ToastHost(
            message = toast,
            // Clears only the toast that went: one set in the same moment stays.
            onDismiss = { gone -> if (toast == gone) toast = null },
        )
    }
}
```

- **Words.** Sentence case, no full stop: the object and the result ("Phone number verified"). A toast is for a step that needs no decision. Use inline errors or an error screen for anything the user must read or act on.
- **Time.** It slides in, rests 4 s (5 s when the message wraps, at least 6 s while TalkBack is running, and as long as the system's "Time to take action" setting asks), and fades out. A swipe toward its edge, or TalkBack's **Dismiss** action, dismisses it early. With animations turned off in the system settings it appears without motion. Pass `duration` to set the rest yourself: it is kept between 0 and 60 s.
- **Edge.** Toasts appear at the top by default. `Auth0ToastHost(edge = Auth0ToastEdge.Bottom)` makes the bottom the screen's default, above the keyboard and the navigation bar, and a message can choose its own, which wins: `Auth0ToastMessage("Copied", style = Auth0ToastStyle.Notice, edge = Auth0ToastEdge.Bottom)`. The edge sets where the toast rests, which way it slides in, and which swipe dismisses it (down at the bottom, up at the top). One screen can show both, one at a time.
- **Icon.** `Auth0ToastMessage("Saved", icon = Auth0ToastIcon.Vector(Icons.Filled.Info))` replaces the check, and `icon = null` removes it. A tinted icon takes the style's icon color. TalkBack doesn't read the icon, so the words must say what it says.
- **Style.** `Auth0ToastStyle.Notice` is a small toast in the brand's primary colors with no icon. `Auth0ToastStyle.Success` is the default. Start from either and change what you need, or build your own. Colors are functions of `Auth0Color`, so they follow a custom theme and dark mode:

```kotlin
val style = Auth0ToastStyle.Success.copy(
    icon = Auth0ToastIcon.Vector(Icons.Filled.Warning),
    iconColor = { Color(0xFFFF9500) },
    layout = Auth0ToastStyle.Layout.Compact, // as big as its words; Card is the design's full-width toast
)

toast = Auth0ToastMessage("Check your connection", style = style)
```

- **Screens.** The toast belongs to the screen it is on, and goes when that screen leaves the composition. A rotation does not: a message you still hold, in a `ViewModel` say, is shown again from the start. Set the message on the screen the user lands on, not the one they are leaving. Create an `Auth0ToastMessage` in an event handler, never while composing: each one is a new toast. Inside a `Scaffold`, put the host outside it, or in its content with `Modifier.consumeWindowInsets(innerPadding)` on the parent, so the bars are not padded twice.
- **TalkBack** announces the message, and focus stays where it was.
- **Alone.** `Auth0Toast("Account created")` is the toast with no placement or timing, to use inside your own layout. It takes a `style` too.
- **Theme.** Colors, type, spacing and shapes come from `Auth0Theme`; the card's sizes are `Auth0Theme.sizes.toastMinHeight` and `toastMaxWidth`.

## Support

For issues and questions:

- [GitHub Issues](https://github.com/auth0/universal-components-android/issues)
- [Auth0 Community](https://community.auth0.com/)
- [Auth0 Support](https://support.auth0.com/)
