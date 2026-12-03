package com.example.aikeyboard.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Whether AI actions may run in the focused field. The keyboard always types normally. */
sealed interface FieldPolicy {
    data object Unknown : FieldPolicy
    data object AiAllowed : FieldPolicy
    data class AiBlocked(val reason: Reason) : FieldPolicy

    enum class Reason(val label: String) {
        Password("Password field"),
        Incognito("Private / incognito field"),
        NonText("Not a text field"),
        BlockedApp("App is on your blocklist"),
        Locked("Unlock your phone to use AI"),
    }

    companion object {
        /** Password managers and authenticators. */
        private val SECRETS_APPS = setOf(
            "com.x8bit.bitwarden", "com.bitwarden.authenticator", "com.agilebits.onepassword",
            "com.lastpass.lpandroid", "com.google.android.apps.authenticator2",
            "com.authy.authy", "com.keepersecurity.passwordmanager",
        )

        /** A starter list of popular banking and payment apps; add yours in Settings > Privacy. */
        val BANKING_APPS = setOf(
            "com.sbi.lotusintouch", "com.snapwork.hdfc", "com.csam.icici.bank.imobile", "com.axis.mobile",
            "com.msf.kbank.mobile", "com.phonepe.app", "com.google.android.apps.nbu.paisa.user",
            "net.one97.paytm", "in.org.npci.upiapp", "com.paypal.android.p2pmobile",
            "com.chase.sig.android", "com.infonow.bofa", "com.wf.wellsfargomobile",
        )

        /** Starter blocklist: AI is off and, if the user allows it, the keyboard hands over to their other one. */
        val DEFAULT_BLOCKED_PACKAGES = SECRETS_APPS + BANKING_APPS

        /** Password fields and blocked (banking, password-manager) apps are where the system keyboard belongs. */
        fun wantsSystemKeyboard(policy: FieldPolicy): Boolean =
            policy is AiBlocked && (policy.reason == Reason.Password || policy.reason == Reason.BlockedApp)

        fun from(info: EditorInfo, userBlocked: Set<String>, unlocked: Boolean = true): FieldPolicy =
            evaluate(info.inputType, info.imeOptions, info.packageName, userBlocked, unlocked)

        /** Pure function so it can be unit-tested without an EditorInfo. */
        fun evaluate(
            inputType: Int,
            imeOptions: Int,
            packageName: String?,
            userBlocked: Set<String>,
            unlocked: Boolean = true,
        ): FieldPolicy {
            if (!unlocked) return AiBlocked(Reason.Locked)
            val cls = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val isPassword = when (cls) {
                InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
            return when {
                isPassword -> AiBlocked(Reason.Password)
                imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 -> AiBlocked(Reason.Incognito)
                cls != InputType.TYPE_CLASS_TEXT -> AiBlocked(Reason.NonText)
                packageName != null && (packageName in userBlocked || packageName in DEFAULT_BLOCKED_PACKAGES) ->
                    AiBlocked(Reason.BlockedApp)
                else -> AiAllowed
            }
        }
    }
}

val FieldPolicy.aiAllowed: Boolean get() = this is FieldPolicy.AiAllowed
