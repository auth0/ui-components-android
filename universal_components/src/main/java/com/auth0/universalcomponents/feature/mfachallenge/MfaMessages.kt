package com.auth0.universalcomponents.feature.mfachallenge

/**
 * The words MFA shows. Set only what you change; anything unset keeps its default, a string resource named
 * `auth0_mfa_<group>_<key>` (so `pushChallenge.resend.cooldown` is `auth0_mfa_push_challenge_resend_cooldown`). Declare
 * a string with that name in your app to translate or change a default for the whole app; use this class to change one
 * place, or to build text that depends on a value.
 *
 * ```
 * MfaMessages {
 *     pushChallenge {
 *         title = "Approve on your phone"
 *         description = { device -> "We sent a request to $device." }
 *         resend { cooldown = { seconds -> "Again in $seconds s" } }
 *     }
 *     errors { rejected { title = "Denied" } }
 * }
 * ```
 */
class MfaMessages private constructor(
    internal val authenticatorList: AuthenticatorList,
    internal val loading: Loading,
    internal val errors: Errors,
    internal val pushChallenge: PushChallenge,
    internal val phoneChallenge: PhoneChallenge,
    internal val emailChallenge: EmailChallenge,
    internal val totpChallenge: TotpChallenge,
    internal val recoveryCodeChallenge: RecoveryCodeChallenge,
    internal val phoneEnrollment: PhoneEnrollment,
) {

    /** A title and a description, either of which can be changed. */
    class Message internal constructor() {
        var title: String? = null
        var description: String? = null
    }

    class AuthenticatorList internal constructor() {
        internal val headers = Headers()

        /** The word at the end of each row of the list of things to set up, which says that tapping it starts the set-up. */
        var setUpAction: String? = null

        fun headers(configure: Headers.() -> Unit) = headers.configure()

        class Headers internal constructor() {
            internal val challenge = Message()
            internal val challengeAdditional = Message()
            internal val enroll = Message()

            /** Above the list in the first round. */
            fun challenge(configure: Message.() -> Unit) = challenge.configure()

            /** Above the list when the server asks for one more factor. */
            fun challengeAdditional(configure: Message.() -> Unit) = challengeAdditional.configure()

            /** Above the list of things to set up. */
            fun enroll(configure: Message.() -> Unit) = enroll.configure()
        }
    }

    class Loading internal constructor() {
        /** What a screen reader says for the loading spinner. */
        var accessibilityLabel: String? = null
    }

    /** One group per [MfaError] case, plus the words for the way out of the error screen. */
    class Errors internal constructor() {
        var startOver: String? = null
        var close: String? = null

        internal val cancelled = Message()
        internal val tokenExpired = Message()
        internal val tokenInvalid = Message()
        internal val rejected = Message()
        internal val tooManyAttempts = Message()
        internal val noEligibleFactors = Message()
        internal val tooManyAuthenticators = Message()
        internal val network = Message()
        internal val unexpected = Message()

        fun cancelled(configure: Message.() -> Unit) = cancelled.configure()

        fun tokenExpired(configure: Message.() -> Unit) = tokenExpired.configure()

        fun tokenInvalid(configure: Message.() -> Unit) = tokenInvalid.configure()

        fun rejected(configure: Message.() -> Unit) = rejected.configure()

        fun tooManyAttempts(configure: Message.() -> Unit) = tooManyAttempts.configure()

        fun noEligibleFactors(configure: Message.() -> Unit) = noEligibleFactors.configure()

        fun tooManyAuthenticators(configure: Message.() -> Unit) = tooManyAuthenticators.configure()

        fun network(configure: Message.() -> Unit) = network.configure()

        /** Shown with the server's own explanation instead of the description, when it gave one. */
        fun unexpected(configure: Message.() -> Unit) = unexpected.configure()
    }

    class PushChallenge internal constructor() {
        internal val row = Message()

        var title: String? = null

        /** Takes the device's name. */
        var description: ((deviceName: String) -> String)? = null

        /** For a device with no name. */
        var descriptionUnnamed: String? = null
        var waiting: String? = null
        var verifyAnotherWay: String? = null
        internal val resend = Resend()

        fun resend(configure: Resend.() -> Unit) = resend.configure()

        /**
         * How the factor looks in the list. The title is the factor's name, and the description sits under it for
         * a device with no name of its own (a named device leads, with the factor's name under it).
         */
        fun row(configure: Message.() -> Unit) = row.configure()

        class Resend internal constructor() {
            var button: String? = null

            /** Takes the seconds left until Resend opens. */
            var cooldown: ((seconds: Int) -> String)? = null
        }
    }

    /** Typing the code that was sent to a phone, by text or by a call. */
    class PhoneChallenge internal constructor() {
        var title: String? = null

        /** For a code sent by text; takes the phone number as the server hides it. */
        var description: ((phoneNumber: String) -> String)? = null

        /** For a code sent by a call; takes the phone number as the server hides it. */
        var descriptionVoice: ((phoneNumber: String) -> String)? = null

        /** The label above the code boxes. */
        var codeLabel: String? = null
        var verifyButton: String? = null

        /** Under the code field after the server refused a code. */
        var wrongCode: String? = null

        /** Under the code field when the code on show has timed out and another can be sent. */
        var expiredCode: String? = null

        /** Under the code field when the last check or resend got no answer. */
        var noConnection: String? = null

        /** Under the code field when a resend was refused as too many. */
        var tooManyRequests: String? = null
        var verifyAnotherWay: String? = null

        /**
         * The first line of the factor's tile in the list for a code sent by text. Takes the phone number as the server
         * hides it. The default words ignore it: the standard list shows the number on the second line.
         */
        var rowText: ((phoneNumber: String) -> String)? = null

        /** The same, for a code sent by a call. */
        var rowVoice: ((phoneNumber: String) -> String)? = null
        internal val resend = Resend()

        fun resend(configure: Resend.() -> Unit) = resend.configure()

        class Resend internal constructor() {
            var button: String? = null

            /** Takes the seconds left until Resend opens. */
            var cooldown: ((seconds: Int) -> String)? = null
        }
    }

    /** Typing the code that was sent to an email address. */
    class EmailChallenge internal constructor() {
        internal val row = Message()

        var title: String? = null

        /** Takes the email address as the server hides it. */
        var description: ((address: String) -> String)? = null

        /** For a code sent when the server gave no address. */
        var descriptionUnnamed: String? = null

        /** The label above the code boxes. */
        var codeLabel: String? = null
        var verifyButton: String? = null

        /** Under the code field after the server refused a code. */
        var wrongCode: String? = null

        /** Under the code field when the code on show has timed out and another can be sent. */
        var expiredCode: String? = null

        /** Under the code field when the last check or resend got no answer. */
        var noConnection: String? = null

        /** Under the code field when a resend was refused as too many. */
        var tooManyRequests: String? = null
        var verifyAnotherWay: String? = null
        internal val resend = Resend()

        fun resend(configure: Resend.() -> Unit) = resend.configure()

        /**
         * How the factor looks in the list. The title is the factor's name, with the address under it; the description
         * sits there instead when the server gave no address.
         */
        fun row(configure: Message.() -> Unit) = row.configure()

        class Resend internal constructor() {
            var button: String? = null

            /** Takes the seconds left until Resend opens. */
            var cooldown: ((seconds: Int) -> String)? = null
        }
    }

    /** Typing the code an authenticator app shows. It names no app: the user's may be any. */
    class TotpChallenge internal constructor() {
        internal val row = Message()

        var title: String? = null

        /** The line under the title. */
        var description: String? = null

        /** The label above the code boxes. */
        var codeLabel: String? = null
        var verifyButton: String? = null

        /** Under the code field after the server refused a code. */
        var wrongCode: String? = null

        /** Under the code field when the last check got no answer. */
        var noConnection: String? = null
        var verifyAnotherWay: String? = null

        /** How the factor looks in the list: its name, with the description under it. */
        fun row(configure: Message.() -> Unit) = row.configure()
    }

    /**
     * Typing a recovery code, then saving the new one that replaces it. A recovery code is the user's own, so no
     * words name a destination.
     */
    class RecoveryCodeChallenge internal constructor() {
        internal val row = Message()

        /** The first line of the screen where the code is typed. */
        var title: String? = null

        /** The line under the title. */
        var description: String? = null

        /** The label above the field, for the code being typed and for the new one. */
        var codeLabel: String? = null

        /** What the empty field says. */
        var placeholder: String? = null

        /** The button that checks the code, and the one that confirms the new code is saved. */
        var continueButton: String? = null

        /** Under the field after the server refused a code. */
        var wrongCode: String? = null

        /**
         * Under the field, under the new code, or on the sheet that could not get one (with [tryAgain]), when the last
         * request got no answer.
         */
        var noConnection: String? = null
        var verifyAnotherWay: String? = null

        /** What a screen reader calls the eye that shows what was typed, and the one that hides it again. */
        var showCode: String? = null
        var hideCode: String? = null

        /** The first line of the screen that shows the new code. */
        var saveTitle: String? = null

        /** The line under it. */
        var saveDescription: String? = null

        /** The small line under the new code. */
        var saveHelper: String? = null

        /** The box above Continue, which has to be ticked first. */
        var savedConfirmation: String? = null

        /** What shows after the new code is copied, where the system shows nothing of its own. */
        var copied: String? = null

        /** What a screen reader calls the copy button. */
        var copyCode: String? = null

        /** The button that asks for the new code again, when it did not come. */
        var tryAgain: String? = null

        /**
         * Under the new code, or on the sheet that could not get one (with [tryAgain]), when the server could not answer.
         * A lost connection says [noConnection] instead.
         */
        var requestFailed: String? = null

        /** How the factor looks in the list: its name, with the description under it. */
        fun row(configure: Message.() -> Unit) = row.configure()
    }

    /**
     * Setting a phone up to be sent codes by text: how it looks in the list, the number sheet and the code sheet. The two
     * sheets share [noConnection] and [edit].
     */
    class PhoneEnrollment internal constructor() {
        internal val row = Message()
        internal val number = Number()
        internal val code = Code()

        /** Under the number, or the code, when the last request got no answer. */
        var noConnection: String? = null

        /** The link after the number on the code sheet, which goes back to change it. */
        var edit: String? = null

        /** How the thing to set up looks in the list: its name, with what it does under it. */
        fun row(configure: Message.() -> Unit) = row.configure()

        fun number(configure: Number.() -> Unit) = number.configure()

        fun code(configure: Code.() -> Unit) = code.configure()

        /** The sheet that asks for the number. */
        class Number internal constructor() {
            var title: String? = null

            /** The line under the title. */
            var description: String? = null

            /** The label above the number field. */
            var label: String? = null
            var continueButton: String? = null

            /** Under the number field when the number can't work, or the server refused it. */
            var invalid: String? = null

            /** Under the number field when too many codes were asked for. */
            var tooManyRequests: String? = null
        }

        /** The sheet that takes the code that was texted. */
        class Code internal constructor() {
            var title: String? = null

            /** The line under the title; takes the number as the user typed it. */
            var description: ((phoneNumber: String) -> String)? = null

            /** The label above the code boxes. */
            var codeLabel: String? = null
            var verifyButton: String? = null

            /** Under the code field after the server refused a code. */
            var wrongCode: String? = null

            /** Under the code field when the code on show has timed out and another can be sent. */
            var expiredCode: String? = null

            /** Under the code field when a resend was refused as too many. */
            var tooManyRequests: String? = null
            internal val resend = Resend()

            fun resend(configure: Resend.() -> Unit) = resend.configure()

            class Resend internal constructor() {
                var button: String? = null

                /** Takes the seconds left until Resend opens. */
                var cooldown: ((seconds: Int) -> String)? = null
            }
        }
    }

    companion object {

        /**
         * Every word its default. One shared instance, so the words are resolved once, not each time the screen that
         * holds the default configuration is drawn again.
         */
        internal val Default: MfaMessages = MfaMessages()

        /** Builds the words to change, from [configure]. With nothing set, every word is its default. */
        operator fun invoke(configure: Builder.() -> Unit = {}): MfaMessages = Builder().apply(configure).build()
    }

    class Builder internal constructor() {
        private val authenticatorList = AuthenticatorList()
        private val loading = Loading()
        private val errors = Errors()
        private val pushChallenge = PushChallenge()
        private val phoneChallenge = PhoneChallenge()
        private val emailChallenge = EmailChallenge()
        private val totpChallenge = TotpChallenge()
        private val recoveryCodeChallenge = RecoveryCodeChallenge()
        private val phoneEnrollment = PhoneEnrollment()

        fun authenticatorList(configure: AuthenticatorList.() -> Unit) = authenticatorList.configure()

        fun loading(configure: Loading.() -> Unit) = loading.configure()

        fun errors(configure: Errors.() -> Unit) = errors.configure()

        fun pushChallenge(configure: PushChallenge.() -> Unit) = pushChallenge.configure()

        fun phoneChallenge(configure: PhoneChallenge.() -> Unit) = phoneChallenge.configure()

        fun emailChallenge(configure: EmailChallenge.() -> Unit) = emailChallenge.configure()

        fun totpChallenge(configure: TotpChallenge.() -> Unit) = totpChallenge.configure()

        fun recoveryCodeChallenge(configure: RecoveryCodeChallenge.() -> Unit) = recoveryCodeChallenge.configure()

        fun phoneEnrollment(configure: PhoneEnrollment.() -> Unit) = phoneEnrollment.configure()

        internal fun build() = MfaMessages(
            authenticatorList,
            loading,
            errors,
            pushChallenge,
            phoneChallenge,
            emailChallenge,
            totpChallenge,
            recoveryCodeChallenge,
            phoneEnrollment,
        )
    }
}
