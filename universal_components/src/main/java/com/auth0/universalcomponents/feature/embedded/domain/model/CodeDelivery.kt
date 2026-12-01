package com.auth0.universalcomponents.feature.embedded.domain.model

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod

/**
 * How the phone number just identified can be sent its code. [ways] are in the order the server lists them, at least
 * one: the first is how the code goes when the user isn't asked, and the user is asked only when there are more.
 * [sentTo] is the number as the server hid it (`XXXXXXXXX0128`); null when it names none, so the screen shows what was
 * typed. A phone number is personal data even hidden, so [toString] leaves [sentTo] out.
 */
internal data class PhoneCodeChoice(
    val sentTo: String?,
    val ways: List<PhoneDeliveryMethod>,
) {
    /** How the code goes when the user isn't asked: the first way the server lists. */
    val usualWay: PhoneDeliveryMethod
        get() = ways.first()

    override fun toString(): String = "PhoneCodeChoice(ways=$ways)"
}

/**
 * What sending a code did. [sentTo] is where the server says it went, as it hides it, for a phone; null for an email,
 * which is shown as typed, and when the server names nothing. [delivery] is how a phone's code went (the code screen
 * says "Calling" for a call, and Resend sends it the same way); null for an email.
 */
internal data class CodeSent(
    val sentTo: String? = null,
    val delivery: PhoneDeliveryMethod? = null,
) {
    override fun toString(): String = "CodeSent(delivery=$delivery)"
}
