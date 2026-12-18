package com.auth0.universalcomponents.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.auth0.universalcomponents.domain.model.AuthenticatorType
import com.auth0.universalcomponents.domain.model.EnrolledAuthenticationMethod
import com.auth0.universalcomponents.domain.network.onError
import com.auth0.universalcomponents.domain.network.onSuccess
import com.auth0.universalcomponents.domain.usecase.DeleteAuthenticationMethodUseCase
import com.auth0.universalcomponents.domain.usecase.GetEnrolledAuthenticatorsUseCase
import com.auth0.universalcomponents.presentation.ui.UiError
import com.auth0.universalcomponents.presentation.ui.waitsForStepUp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EnrolledUiState(
    val loading: Boolean = false,
    val authenticators: List<EnrolledAuthenticationMethod> = emptyList(),
    val uiError: UiError? = null
)

/**
 * ViewModel for MFAEnrolledItem screen
 * Fetches and manages confirmed authentication methods for a specific type
 */
class EnrolledAuthenticatorViewModel(
    private val getEnrolledAuthenticatorsUseCase: GetEnrolledAuthenticatorsUseCase,
    private val deleteAuthenticationMethodUseCase: DeleteAuthenticationMethodUseCase,
    private val authenticatorType: AuthenticatorType
) : ViewModel() {

    private val _uiState =
        MutableStateFlow(EnrolledUiState())

    val uiState: StateFlow<EnrolledUiState> = _uiState
        .onStart {
            if (_uiState.value.uiError?.waitsForStepUp != true) {
                fetchEnrolledAuthenticators(authenticatorType)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5000),
            initialValue = EnrolledUiState()
        )

    private var cachedAuthenticators: List<EnrolledAuthenticationMethod> = emptyList()

    /**
     * Fetches authentication methods for the specified authenticator type
     * Only returns confirmed methods
     */
    fun fetchEnrolledAuthenticators(authenticatorType: AuthenticatorType) {
        _uiState.update {
            it.copy(loading = true, uiError = null)
        }

        viewModelScope.launch {
            getEnrolledAuthenticatorsUseCase(authenticatorType)
                .onSuccess { data ->
                    cachedAuthenticators = data // Update cache
                    _uiState.update {
                        it.copy(
                            loading = false,
                            authenticators = data
                        )
                    }
                }
                .onError { error ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            uiError = UiError(
                                error,
                                {
                                    fetchEnrolledAuthenticators(authenticatorType)
                                }
                            )
                        )
                    }
                }
        }
    }

    /**
     * Deletes an authentication method and updates the list
     *
     * @param authenticationMethodId The ID of the authentication method to delete
     */
    fun deleteAuthenticationMethod(authenticationMethodId: String) {
        _uiState.update {
            it.copy(loading = true, uiError = null)
        }

        viewModelScope.launch {
            val updatedList = cachedAuthenticators.filter { it.id != authenticationMethodId }

            deleteAuthenticationMethodUseCase(authenticationMethodId)
                .onSuccess {
                    cachedAuthenticators = updatedList
                    _uiState.update {
                        it.copy(
                            loading = false,
                            authenticators = cachedAuthenticators

                        )
                    }
                }
                .onError { err ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            uiError = UiError(
                                err,
                                {
                                    deleteAuthenticationMethod(authenticationMethodId)
                                }
                            )
                        )
                    }
                }
        }
    }
}
