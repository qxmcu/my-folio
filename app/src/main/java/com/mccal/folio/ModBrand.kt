package com.mccal.folio

/*
 * Tellerium Launcher (my-folio mod): the brand switches. Tellerium is built on Folio by McCal (MIT); the original author is
 * credited in the README and in Settings › Credits. Upstream code stays as it is; the name is swapped at build time
 * (app/build.gradle.kts, "Tellerium strings") and the support pages are hidden here.
 */
internal object ModBrand {
    const val NAME = "Tellerium"
    const val FULL_NAME = "Tellerium Launcher"
    /** No donation, Ko-fi or supporter pages, rows, reminders or notifications. */
    const val HIDE_SUPPORT = true
    val supportPages = setOf(CustomizationPage.SUPPORT, CustomizationPage.SUPPORTER, CustomizationPage.SUPPORTERS)
}
