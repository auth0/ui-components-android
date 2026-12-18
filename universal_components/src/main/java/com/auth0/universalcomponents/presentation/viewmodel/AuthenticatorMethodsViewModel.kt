package com.auth0.universalcomponents.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.auth0.universalcomponents.domain.model.AuthenticatorType
import com.auth0.universalcomponents.domain.network.onError
import com.auth0.universalcomponents.domain.network.onSuccess
import com.auth0.universalcomponents.domain.usecase.GetEnabledAuthenticatorMethodsUseCase
import com.auth0.universalcomponents.presentation.ui.UiError
import com.auth0.universalcomponents.presentation.ui.utils.toAuthenticatorUiModel
import com.auth0.universalcomponents.presentation.ui.utils.toPrimaryAuthenticatorUiModel
import com.auth0.universalcomponents.presentation.ui.waitsForStepUp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Data class representing the UI data for primary authenticator methods
 * @property id Unique identifier for the authenticator
 * @property title Display title for the authenticator method
 * @property createdAt Timestamp when the authenticator was created
 */
data class PrimaryAuthenticatorUiData(
    val id: String,
    val title: String,
    val createdAt: String
)

/**
 * Data class representing the UI data for secondary authenticator methods (MFA)
 * @property title Display title for the authenticator method
 * @property type [AuthenticatorType] for the authenticator
 * @property confirmed Whether the authenticator has been enrolled or not
 */
data class SecondaryAuthenticatorUiData(
    val title: String,
    val type: AuthenticatorType,
    val confirmed: Boolean
)

/**
 * Sealed interface representing the different UI states for authenticator methods
 */
sealed interface AuthenticatorUiState {
    object Loading : AuthenticatorUiState
    data class Success(
        val primaryData: List<PrimaryAuthenticatorUiData>,
        val secondaryData: List<SecondaryAuthenticatorUiData>
    ) : AuthenticatorUiState

    data class Error(val error: UiError) : AuthenticatorUiState
}

class AuthenticatorMethodsViewModel(
    private val getEnabledAuthenticatorMethodsUseCase: GetEnabledAuthenticatorMethodsUseCase,
) : ViewModel() {

    private val _uiState: MutableStateFlow<AuthenticatorUiState> =
        MutableStateFlow(AuthenticatorUiState.Loading)

    val uiState: StateFlow<AuthenticatorUiState> = _uiState
        .onStart {
            val state = _uiState.value
            if (state !is AuthenticatorUiState.Error || !state.error.waitsForStepUp) {
                fetchAuthenticatorMethods()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5000),
            initialValue = AuthenticatorUiState.Loading
        )

    fun fetchAuthenticatorMethods() {
        viewModelScope.launch {
            _uiState.value = AuthenticatorUiState.Loading

            getEnabledAuthenticatorMethodsUseCase()
                .onSuccess { authenticatorMethods ->
                    val primaryUiData = authenticatorMethods.primaryAuthenticators.map {
                        it.toPrimaryAuthenticatorUiModel()
                    }
                    val secondaryUiData = authenticatorMethods.secondaryAuthenticators.map {
                        it.toAuthenticatorUiModel()
                    }

                    _uiState.value = AuthenticatorUiState.Success(
                        primaryData = primaryUiData,
                        secondaryData = secondaryUiData
                    )
                }
                .onError {
                    _uiState.value = AuthenticatorUiState.Error(
                        UiError(it, { fetchAuthenticatorMethods() })
                    )
                }
        }
    }
}
