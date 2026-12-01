package com.auth0.android.sample

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.auth0.android.Auth0
import com.auth0.android.authentication.AuthenticationAPIClient
import com.auth0.android.authentication.storage.CredentialsManager
import com.auth0.android.authentication.storage.SharedPreferencesStorage
import com.auth0.android.provider.WebAuthProvider
import com.auth0.android.request.DefaultClient
import com.auth0.android.sample.ui.navigation.AppRoute
import com.auth0.android.sample.ui.screens.AppearanceScreen
import com.auth0.android.sample.ui.screens.ChooseSignInScreen
import com.auth0.android.sample.ui.screens.DashboardDestination
import com.auth0.android.sample.ui.screens.DashboardScreen
import com.auth0.android.sample.ui.screens.DocsScreen
import com.auth0.android.sample.ui.screens.EmbeddedLogin
import com.auth0.android.sample.ui.screens.ExploreLoginScreen
import com.auth0.android.sample.ui.screens.FavoritesScreen
import com.auth0.android.sample.ui.screens.LoginSecurityScreen
import com.auth0.android.sample.ui.screens.ProfileScreen
import com.auth0.android.sample.ui.screens.SessionsScreen
import com.auth0.android.sample.ui.screens.Settings
import com.auth0.android.sample.ui.screens.TokensScreen
import com.auth0.android.sample.ui.screens.UpdateFullNameScreen
import com.auth0.android.sample.ui.theme.UniversalComponentsTheme
import com.auth0.android.sample.ui.util.LoginMethod
import com.auth0.android.sample.ui.util.LoginSession
import com.auth0.android.sample.ui.viewmodels.AppearanceViewModel
import com.auth0.android.sample.ui.viewmodels.AuthState
import com.auth0.android.sample.ui.viewmodels.AuthViewModel
import com.auth0.universalcomponents.Auth0UniversalComponents
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaErrorHandling
import com.auth0.universalcomponents.presentation.ui.components.toast.Auth0ToastMessage
import com.auth0.universalcomponents.theme.Auth0Theme
import com.auth0.universalcomponents.token.DefaultTokenProvider

class MainActivity : ComponentActivity() {

    private val account: Auth0 by lazy {
        val account = Auth0.getInstance(
            getString(R.string.com_auth0_client_id),
            getString(R.string.com_auth0_domain)
        )
        account.networkingClient = DefaultClient(enableLogging = true)
        account
    }

    private val authClient: AuthenticationAPIClient by lazy {
        AuthenticationAPIClient(account)
    }

    private val credentialsManager: CredentialsManager by lazy {
        CredentialsManager(authClient, SharedPreferencesStorage(this))
    }

    private val loginSession: LoginSession by lazy {
        LoginSession(this)
    }

    private val audience: String by lazy {
        "https://${getString(R.string.com_auth0_domain)}/api/v2/"
    }

    val webAuthProvider by lazy {
        WebAuthProvider.login(account)
            .withScheme(getString(R.string.com_auth0_scheme))
    }

    private val logoutBuilder by lazy {
        WebAuthProvider.logout(account)
            .withScheme(getString(R.string.com_auth0_scheme))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        Auth0UniversalComponents.initialize(
            this,
            account,
            DefaultTokenProvider(
                credentialsManager,
            ),
            scheme = getString(R.string.com_auth0_scheme)
        )
        setContent {
            UniversalComponentsTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    SampleApp(
                        credentialsManager = credentialsManager,
                        webAuthProvider = webAuthProvider,
                        logoutBuilder = logoutBuilder,
                        loginSession = loginSession,
                        authClient = authClient,
                        audience = audience
                    )
                }
            }
        }
    }
}

@Composable
fun SampleApp(
    credentialsManager: CredentialsManager,
    webAuthProvider: WebAuthProvider.Builder,
    logoutBuilder: WebAuthProvider.LogoutBuilder,
    loginSession: LoginSession,
    authClient: AuthenticationAPIClient,
    audience: String,
    authViewModel: AuthViewModel = viewModel(),
    appearanceViewModel: AppearanceViewModel = viewModel()
) {
    val navController = rememberNavController()
    // Kept here, above the screens, so a toast asked for on the login is shown on the Dashboard that follows it.
    var accountCreatedToast by remember { mutableStateOf<Auth0ToastMessage?>(null) }
    val userProfile by authViewModel.userProfile.collectAsStateWithLifecycle()
    val appliedTheme by appearanceViewModel.appliedOption.collectAsStateWithLifecycle()

    val authState by authViewModel.authState.collectAsStateWithLifecycle()


    LaunchedEffect(authState) {
        when (authState) {
            is AuthState.Authenticated -> {
                credentialsManager.saveCredentials((authState as AuthState.Authenticated).credentials)
                loginSession.record(LoginMethod.UNIVERSAL)
                navController.navigate(AppRoute.Dashboard) {
                    popUpTo<AppRoute.ChooseSignIn> { inclusive = true }
                }
                authViewModel.onAuthStateHandled()
            }

            is AuthState.Error -> {
                Log.e("SampleApp", "Auth error: ${(authState as AuthState.Error).message}")
                navController.navigate(AppRoute.ChooseSignIn) {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
                authViewModel.onAuthStateHandled()
            }

            else -> {
                Log.d("SampleApp", "Auth state: $authState")
            }
        }
    }

    LaunchedEffect(Unit) {
        authViewModel.loggedOut.collect {
            navController.navigate(AppRoute.ChooseSignIn) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    // Decided once, so a recomposition can't re-pick the start screen or reload the profile.
    val hasValidSession = rememberSaveable { credentialsManager.hasValidCredentials() }
    LaunchedEffect(Unit) {
        if (hasValidSession) authViewModel.loadProfileFromCredentials(credentialsManager)
    }
    val startDestination = if (hasValidSession) AppRoute.Dashboard else AppRoute.ChooseSignIn

    Auth0Theme(
        configuration = appliedTheme.configuration,
        darkTheme = appliedTheme.darkTheme
    ) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
        ) {

            composable<AppRoute.ChooseSignIn> {
                val context = LocalContext.current
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    authViewModel.loginError.collect { message ->
                        snackbarHostState.showSnackbar(message)
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    containerColor = androidx.compose.ui.graphics.Color.Transparent
                ) { _ ->
                    ChooseSignInScreen(
                        onHostedLogin = { authViewModel.login(context, webAuthProvider) },
                        onEmbeddedLogin = { navController.navigate(AppRoute.EmbeddedLogin) },
                        onSettings = { navController.navigate(AppRoute.Appearance) },
                        isLoading = authState is AuthState.Loading
                    )
                }
            }

            composable<AppRoute.EmbeddedLogin> {
                val context = LocalContext.current
                // Embedded login against the real /e/authorize API (email code). The library hands
                // back the credentials and never stores them: save them the same way the hosted-login
                // path does, load the profile, then land on the Dashboard.
                EmbeddedLogin(
                    onBack = { navController.popBackStack() },
                    onAuthenticated = { credentials ->
                        credentialsManager.saveCredentials(credentials)
                        loginSession.record(LoginMethod.EMBEDDED)
                        authViewModel.loadProfileFromCredentials(credentialsManager)
                        navController.navigate(AppRoute.Dashboard) {
                            popUpTo<AppRoute.ChooseSignIn> { inclusive = true }
                        }
                    },
                    onMfaError = { error ->
                        // The error's name only: its cause and server message can carry account details.
                        Log.w("SampleApp", "MFA ended with $error")
                        if (error is MfaError.NoEligibleFactors) {
                            // No second factor this app supports: fall back to Universal Login. If that doesn't sign
                            // the user in (they back out of the browser, or it fails), leave this screen: its
                            // spinner would never end.
                            authViewModel.login(context, webAuthProvider, onNotSignedIn = { navController.popBackStack() })
                            MfaErrorHandling.Handled
                        } else {
                            MfaErrorHandling.NotHandled
                        }
                    },
                    onAccountCreated = { accountCreatedToast = Auth0ToastMessage("Account created") },
                    themeConfiguration = appliedTheme.configuration,
                )
            }

            composable<AppRoute.ExploreLogin> {
                ExploreLoginScreen(
                    onBack = { navController.popBackStack() }
                )
            }


            composable<AppRoute.Dashboard> {
                // Gone with the screen it was shown on, so a later sign-in does not show it again.
                DisposableEffect(Unit) { onDispose { accountCreatedToast = null } }
                DashboardScreen(
                    userName = userProfile.name,
                    toast = accountCreatedToast,
                    // Clears only the toast that went: one set in the same moment stays.
                    onToastDismiss = { gone -> if (accountCreatedToast == gone) accountCreatedToast = null },
                    onNavigate = { destination ->
                        when (destination) {
                            DashboardDestination.Profile -> navController.navigate(AppRoute.Profile)
                            DashboardDestination.LoginSecurity -> navController.navigate(AppRoute.LoginSecurity)
                            DashboardDestination.Tokens -> navController.navigate(AppRoute.Tokens)
                            DashboardDestination.Sessions -> navController.navigate(AppRoute.Sessions)
                            DashboardDestination.Docs -> navController.navigate(AppRoute.Docs)
                            DashboardDestination.Favorites -> navController.navigate(AppRoute.Favorites)
                        }
                    },
                    onLogout = {
                        // Navigation follows `loggedOut`, so a failed or cancelled logout stays here.
                        authViewModel.logout(
                            navController.context,
                            credentialsManager,
                            logoutBuilder,
                            loginSession
                        )
                    }
                )
            }

            // --- Profile ---
            composable<AppRoute.Profile> {
                ProfileScreen(
                    userName = userProfile.name,
                    userEmail = userProfile.email,
                    currentTheme = appliedTheme.label,
                    onBack = { navController.popBackStack() },
                    onEditName = { navController.navigate(AppRoute.UpdateFullName) },
                    onTheme = { navController.navigate(AppRoute.Appearance) }
                )
            }

            composable<AppRoute.UpdateFullName> {
                val nameParts =
                    userProfile.name.trim().split("\\s+".toRegex(), limit = 2).map { it.trim() }
                UpdateFullNameScreen(
                    currentFirstName = nameParts.getOrElse(0) { "" },
                    currentLastName = nameParts.getOrElse(1) { "" },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<AppRoute.LoginSecurity> {
                LoginSecurityScreen(
                    onBack = { navController.navigateUp() },
                    onManageMfa = {
                        navController.navigate(AppRoute.Settings)
                    },
                    themeConfiguration = appliedTheme.configuration
                )
            }

            // --- Appearance ---
            composable<AppRoute.Appearance> {
                AppearanceScreen(
                    onBack = { navController.popBackStack() },
                    appearanceViewModel = appearanceViewModel
                )
            }

            // --- Placeholder Screens ---
            composable<AppRoute.Tokens> {
                TokensScreen(onBack = { navController.popBackStack() })
            }
            composable<AppRoute.Sessions> {
                SessionsScreen(onBack = { navController.popBackStack() })
            }
            composable<AppRoute.Docs> {
                DocsScreen(onBack = { navController.popBackStack() })
            }
            composable<AppRoute.Favorites> {
                FavoritesScreen(onBack = { navController.popBackStack() })
            }

            // --- Settings (MFA) ---
            composable<AppRoute.Settings> {
                Settings(themeConfiguration = appliedTheme.configuration)
            }
        }
    }
}
