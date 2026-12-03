package com.example.aikeyboard.core.dictation

import kotlinx.serialization.Serializable

/** How dictated text is written. Wispr Flow calls these "styles"; here each app category gets one. */
@Serializable
enum class DictationStyle(val label: String, val rule: String) {
    /** No AI call at all: filler words and spoken commands are cleaned up on the phone. Instant and offline. */
    Raw("As spoken", ""),
    Natural("Natural", "Clean, natural prose with correct punctuation and capitalisation. Keep the speaker's own voice and wording."),
    Casual("Casual", "Relaxed texting style: short sentences, contractions, light punctuation, and no full stop after a single short sentence."),
    Formal("Formal", "Polished, professional tone: complete sentences, no slang or contractions, correct grammar."),
}

/** Where the text is going. Only this category (never the app's name) is ever sent to the AI. */
enum class AppCategory(val label: String, val hint: String) {
    Chat("Personal messages", "a personal chat or messaging app"),
    Work("Work chat", "a workplace chat such as Slack or Teams"),
    Email("Email", "an email"),
    Other("Everything else", "a text field in an app"),
}

object AppCategories {
    private val chat = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.facebook.orca", "com.instagram.android", "com.google.android.apps.messaging",
        "com.samsung.android.messaging", "com.discord", "com.snapchat.android", "jp.naver.line.android",
        "com.viber.voip", "com.tencent.mm", "com.twitter.android", "com.reddit.frontpage",
    )
    private val work = setOf(
        "com.Slack", "com.microsoft.teams", "com.google.android.apps.dynamite", "com.linkedin.android",
        "us.zoom.videomeetings", "com.atlassian.android.jira.core", "com.asana.app", "com.notion.id",
    )
    private val email = setOf(
        "com.google.android.gm", "com.microsoft.office.outlook", "ch.protonmail.android",
        "com.yahoo.mobile.client.android.mail", "com.fsck.k9", "com.samsung.android.email.provider",
        "me.bluemail.mail", "com.readdle.spark", "com.superhuman.mail",
    )

    fun of(packageName: String?): AppCategory = when (packageName) {
        null -> AppCategory.Other
        in chat -> AppCategory.Chat
        in work -> AppCategory.Work
        in email -> AppCategory.Email
        else -> AppCategory.Other
    }

    private val desktopChat = setOf(
        "com.apple.MobileSMS", "net.whatsapp.WhatsApp", "ru.keepcoder.Telegram", "org.whispersystems.signal-desktop",
        "com.hnc.Discord", "com.facebook.archon", "jp.naver.line.mac", "com.tencent.xinWeChat",
    )
    private val desktopWork = setOf(
        "com.tinyspeck.slackmacgap", "com.microsoft.teams2", "com.microsoft.teams", "us.zoom.xos",
        "com.linear", "notion.id", "com.atlassian.jira",
    )
    private val desktopEmail = setOf(
        "com.apple.mail", "com.microsoft.Outlook", "com.google.Gmail", "ch.protonmail.desktop",
        "com.readdle.smartemail-Mac", "com.superhuman.electron",
    )

    /** Same idea as [of], for the frontmost app's macOS bundle identifier. */
    fun ofBundle(bundleId: String?): AppCategory = when (bundleId) {
        null -> AppCategory.Other
        in desktopChat -> AppCategory.Chat
        in desktopWork -> AppCategory.Work
        in desktopEmail -> AppCategory.Email
        else -> AppCategory.Other
    }

    fun defaultStyle(category: AppCategory): DictationStyle = when (category) {
        AppCategory.Chat -> DictationStyle.Casual
        AppCategory.Work -> DictationStyle.Natural
        AppCategory.Email -> DictationStyle.Formal
        AppCategory.Other -> DictationStyle.Natural
    }
}
