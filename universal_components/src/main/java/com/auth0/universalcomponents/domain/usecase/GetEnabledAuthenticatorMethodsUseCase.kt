package com.auth0.universalcomponents.domain.usecase

import com.auth0.android.result.AuthenticationMethod
import com.auth0.android.result.Factor
import com.auth0.android.result.MfaAuthenticationMethod
import com.auth0.universalcomponents.domain.error.Auth0Error
import com.auth0.universalcomponents.domain.model.AuthenticatorMethod
import com.auth0.universalcomponents.domain.model.AuthenticatorType
import com.auth0.universalcomponents.domain.model.PrimaryAuthenticator
import com.auth0.universalcomponents.domain.model.SecondaryAuthenticator
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.domain.network.safeCall
import com.auth0.universalcomponents.domain.repository.MyAccountRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * UseCase that fetches enabled primary and secondary authenticator methods
 */
class GetEnabledAuthenticatorMethodsUseCase(
    private val repository: MyAccountRepository,
) {
    private companion object {
        private const val REQUIRED_SCOPES_FACTORS = "read:me:factors"
        private const val REQUIRED_SCOPES_AUTHENTICATION = "read:me:authentication_methods"
        private const val STEP_UP_SCOPES = "$REQUIRED_SCOPES_FACTORS $REQUIRED_SCOPES_AUTHENTICATION"
    }

    /**
     * A step-up asked for by either call covers both scopes, so the user signs in once for this screen.
     */
    suspend operator fun invoke(): Result<AuthenticatorMethod, Auth0Error> =
        safeCall {
            try {
                coroutineScope {
                    val factorsDeferred = async {
                        repository.getFactors(REQUIRED_SCOPES_FACTORS)
                    }
                    val authMethodsDeferred = async {
                        repository.getAuthenticatorMethods(REQUIRED_SCOPES_AUTHENTICATION)
                    }

                    val (factors, authMethods) = Pair(
                        factorsDeferred.await(),
                        authMethodsDeferred.await()
                    )
                    mapAuthenticatorMethods(factors, authMethods)
                }
            } catch (e: Auth0Error.MfaRequired) {
                throw e.copy(mfaScope = STEP_UP_SCOPES)
            }
        }

    /**
     * Separates [PrimaryAuthenticator] and [SecondaryAuthenticator] and maps factors to
     * [SecondaryAuthenticator] methods
     */
    private fun mapAuthenticatorMethods(
        factors: List<Factor>,
        authMethods: List<AuthenticationMethod>
    ): AuthenticatorMethod {
        val (secondaryAuthenticator, primaryAuthenticator) = authMethods
            .partition {
                it is MfaAuthenticationMethod
            }

        val primaryAuthMethods =
            primaryAuthenticator.filterIsInstance<com.auth0.android.result.PasskeyAuthenticationMethod>()
                .map {
                    PrimaryAuthenticator(
                        it.id,
                        it.type,
                        it.createdAt,
                        it.identityUserId
                    )
                }

        val authMethodsByType = secondaryAuthenticator.groupBy { it.type }
        val secondaryAuthMethods = factors.distinctBy { it.type }.mapNotNull { factor ->
            val authenticatorType = mapTypeToAuthenticatorType(factor.type) ?: return@mapNotNull null

            val hasConfirmedAuthMethod = authMethodsByType[factor.type]
                ?.any {
                    it is MfaAuthenticationMethod && it.confirmed == true
                } ?: false

            SecondaryAuthenticator(
                type = authenticatorType,
                confirmed = hasConfirmedAuthMethod,
                usage = factor.usage ?: emptyList()
            )
        }

        return AuthenticatorMethod(primaryAuthMethods, secondaryAuthMethods)
    }

    /**
     * Maps authentication method type to AuthenticatorType enum
     */
    private fun mapTypeToAuthenticatorType(type: String): AuthenticatorType? {
        return when (type.lowercase()) {
            "totp" -> AuthenticatorType.TOTP
            "phone" -> AuthenticatorType.PHONE
            "email" -> AuthenticatorType.EMAIL
            "push-notification" -> AuthenticatorType.PUSH
            "recovery-code" -> AuthenticatorType.RECOVERY_CODE
            "passkey" -> AuthenticatorType.PASSKEY
            else -> null
        }
    }
}
