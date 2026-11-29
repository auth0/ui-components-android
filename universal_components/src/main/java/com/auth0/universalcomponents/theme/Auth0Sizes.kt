package com.auth0.universalcomponents.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Auth0 size tokens defining standard component dimensions.
 *
 * Provides consistent sizing for buttons, inputs, OTP fields, code containers, and icons
 * across the design system.
 */
data class Auth0Sizes(
    /** Standard height for primary and secondary buttons. */
    val buttonHeight: Dp,
    /** Standard height for text input fields. */
    val inputHeight: Dp,
    /** Width of individual OTP digit input fields. */
    val otpFieldWidth: Dp,
    /** Height of individual OTP digit input fields. */
    val otpFieldHeight: Dp,
    /** Height for recovery code display containers. */
    val codeContainerHeight: Dp,
    /** Small icon size for inline or secondary icons. */
    val iconSmall: Dp,
    /** Medium icon size for standard interactive icons. */
    val iconMedium: Dp,
    /** Large icon size for prominent or featured icons. */
    val iconLarge: Dp,
    /** Default padding value used */
    val padding: Dp,

    /**
     *  Larger padding value
     */
    val paddingLarge: Dp,

    // Added after the first release, so a set of sizes written before them keeps compiling and gets these.

    /** Height of the brand logo on the entry screens; its width follows its shape. */
    val logoHeight: Dp = 40.dp,
    /** Size of the icon above the title on a status screen, such as the check on the "signed in" screen. */
    val statusIcon: Dp = 44.dp,
    /** Height of a one-line toast. A longer message grows it. */
    val toastMinHeight: Dp = 56.dp,
    /** Widest a toast gets, so it doesn't stretch across a tablet or a foldable. */
    val toastMaxWidth: Dp = 370.dp,
) {
    companion object {
        fun default(): Auth0Sizes = Auth0Sizes(
            buttonHeight = 56.dp,
            inputHeight = 68.dp,
            otpFieldWidth = 52.dp,
            otpFieldHeight = 60.dp,
            codeContainerHeight = 56.dp,
            iconSmall = 16.dp,
            iconMedium = 24.dp,
            iconLarge = 32.dp,
            padding = 16.dp,
            paddingLarge = 24.dp
        )
    }
}
