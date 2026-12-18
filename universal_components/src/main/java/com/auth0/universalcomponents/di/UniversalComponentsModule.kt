package com.auth0.universalcomponents.di

import com.auth0.android.embedded.EmbeddedAuthClient
import com.auth0.universalcomponents.Auth0UniversalComponents
import com.auth0.universalcomponents.data.MyAccountProvider
import com.auth0.universalcomponents.data.TokenManager
import com.auth0.universalcomponents.data.embeddedauth.EmbeddedAuthSteps
import com.auth0.universalcomponents.data.repository.MyAccountRepositoryImpl
import com.auth0.universalcomponents.data.repository.UserRepositoryImpl
import com.auth0.universalcomponents.di.viewmodelfactory.AuthenticatorMethodViewModelFactory
import com.auth0.universalcomponents.di.viewmodelfactory.EnrollmentViewModelFactory
import com.auth0.universalcomponents.di.viewmodelfactory.MFAEnrolledItemViewModelFactory
import com.auth0.universalcomponents.di.viewmodelfactory.PasskeyViewModelFactory
import com.auth0.universalcomponents.domain.model.AuthenticatorType
import com.auth0.universalcomponents.domain.repository.MyAccountRepository
import com.auth0.universalcomponents.domain.repository.UserRepository
import com.auth0.universalcomponents.domain.usecase.DeleteAuthenticationMethodUseCase
import com.auth0.universalcomponents.domain.usecase.EnrollAuthenticatorUseCase
import com.auth0.universalcomponents.domain.usecase.GetEnabledAuthenticatorMethodsUseCase
import com.auth0.universalcomponents.domain.usecase.GetEnrolledAuthenticatorsUseCase
import com.auth0.universalcomponents.domain.usecase.GetUserInfoUseCase
import com.auth0.universalcomponents.domain.usecase.VerifyAuthenticatorUseCase
import com.auth0.universalcomponents.feature.embedded.EmbeddedLoginPreference
import com.auth0.universalcomponents.feature.embedded.data.repository.EmbeddedLoginRepositoryImpl
import com.auth0.universalcomponents.feature.embedded.di.LoginFlowViewModelFactory
import com.auth0.universalcomponents.feature.embedded.signup.data.repository.EmbeddedSignupRepositoryImpl
import com.auth0.universalcomponents.feature.embedded.signup.di.SignupViewModelFactory
import com.auth0.universalcomponents.feature.mfachallenge.data.repository.MfaRepositoryImpl

object UniversalComponentsModule {

    // Viewmodel factories
    fun provideAuthenticatorMethodViewModelFactory(): AuthenticatorMethodViewModelFactory {
        return AuthenticatorMethodViewModelFactory(
            getEnabledAuthenticatorMethodsUseCase = provideEnabledAuthenticatorMethodsUseCase()
        )
    }

    fun provideMFAEnrolledItemViewModelFactory(authenticatorType: AuthenticatorType): MFAEnrolledItemViewModelFactory {
        return MFAEnrolledItemViewModelFactory(
            getEnrolledAuthenticatorsUseCase = provideGetEnrolledAuthenticatorsUseCase(),
            deleteAuthenticationMethodUseCase = provideDeleteAuthenticationMethodUseCase(),
            authenticatorType = authenticatorType
        )
    }

    fun provideEnrollmentViewModelFactory(
        authenticatorType: AuthenticatorType,
        startDefaultEnrollment: Boolean = true
    ): EnrollmentViewModelFactory {
        return EnrollmentViewModelFactory(
            enrollAuthenticatorUseCase = provideEnrollAuthenticatorUseCase(),
            verifyAuthenticatorUseCase = provideVerifyAuthenticatorUseCase(),
            getUserInfoUseCase = provideGetUserInfoUseCase(),
            authenticatorType = authenticatorType,
            startDefaultEnrollment = startDefaultEnrollment
        )
    }

    fun providePasskeyViewModelFactory(): PasskeyViewModelFactory {
        return PasskeyViewModelFactory(
            repository = provideMyAccountRepository(),
            passkeyConfiguration = com.auth0.universalcomponents.Auth0UniversalComponents.passkeyConfiguration,
        )
    }

    /**
     * One SDK client per login flow: it keeps the session, so the first factor and MFA share it, through the same
     * [EmbeddedAuthSteps] so only one step runs on it at a time.
     *
     * [offersSignup] is the app's `signup = EmbeddedLoginSignup.Offered`. The login's capabilities leave out sign-up's
     * two steps unless it is set, so the server lists no sign-up (and the login shows no link) when the app chose
     * `Hidden`. It defaults to off here because the screen always passes it; a sign-up screen on its own needs no flag,
     * as signing up is all it does.
     *
     * [offersPasskey] is the app's `passkey = EmbeddedLoginPasskey.Offered`: without it the server isn't told the login
     * can use a passkey, and the first screen shows no passkey button.
     */
    internal fun provideLoginFlowViewModelFactory(
        connection: String,
        preference: EmbeddedLoginPreference = EmbeddedLoginPreference.Server,
        offersSignup: Boolean = false,
        offersPasskey: Boolean = false,
    ): LoginFlowViewModelFactory {
        val steps = EmbeddedAuthSteps(EmbeddedAuthClient(Auth0UniversalComponents.account))
        return LoginFlowViewModelFactory(
            repository = EmbeddedLoginRepositoryImpl(
                steps = steps,
                connection = connection,
                preference = preference,
                offersSignup = offersSignup,
                offersPasskey = offersPasskey,
            ),
            mfaRepository = MfaRepositoryImpl(steps),
        )
    }

    /**
     * A sign-up has its own SDK client and session, not the login's, so it is built apart and a login that is left or
     * started again never touches it.
     *
     * The MFA repository that runs the set-up of a second factor is built here, on the same steps as the sign-up, so both
     * carry on the one session (as the login's does for its MFA).
     *
     * [offersPasskey] is the app's `passkey = EmbeddedLoginPasskey.Offered`: without it the server's offer to create a
     * passkey with the account is never read, so the sign-up only ever creates the account with a password or none.
     */
    internal fun provideSignupViewModelFactory(
        connection: String,
        offersPasskey: Boolean = false,
    ): SignupViewModelFactory = SignupViewModelFactory {
        val steps = EmbeddedAuthSteps(EmbeddedAuthClient(Auth0UniversalComponents.account))
        EmbeddedSignupRepositoryImpl(
            steps = steps,
            connection = connection,
            mfa = MfaRepositoryImpl(steps),
            offersPasskey = offersPasskey,
        )
    }

    // Use cases
    private fun provideEnabledAuthenticatorMethodsUseCase(): GetEnabledAuthenticatorMethodsUseCase {
        return GetEnabledAuthenticatorMethodsUseCase(
            repository = provideMyAccountRepository(),
        )
    }

    private fun provideGetEnrolledAuthenticatorsUseCase(): GetEnrolledAuthenticatorsUseCase {
        return GetEnrolledAuthenticatorsUseCase(
            repository = provideMyAccountRepository()
        )
    }

    private fun provideDeleteAuthenticationMethodUseCase(): DeleteAuthenticationMethodUseCase {
        return DeleteAuthenticationMethodUseCase(
            repository = provideMyAccountRepository()
        )
    }

    private fun provideEnrollAuthenticatorUseCase(): EnrollAuthenticatorUseCase {
        return EnrollAuthenticatorUseCase(
            repository = provideMyAccountRepository()
        )
    }

    private fun provideVerifyAuthenticatorUseCase(): VerifyAuthenticatorUseCase {
        return VerifyAuthenticatorUseCase(
            repository = provideMyAccountRepository()
        )
    }

    private fun provideMyAccountRepository(): MyAccountRepository {
        return MyAccountRepositoryImpl(MyAccountProvider(), provideTokenManager())
    }

    private fun provideCredentialsRepository(): UserRepository {
        return UserRepositoryImpl(Auth0UniversalComponents.tokenProvider)
    }

    fun provideGetUserInfoUseCase(): GetUserInfoUseCase {
        return GetUserInfoUseCase(
            userRepository = provideCredentialsRepository()
        )
    }

    private fun provideTokenManager(): TokenManager {
        return TokenManager.getInstance()
    }
}
