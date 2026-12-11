package com.myphone.dialer.ui.audit

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// One class per screen size / font size, all running the same catalog in UiLayoutAuditTests.
// Native graphics so text is measured with the real font, as on a phone.

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class UiAuditCompactPhoneTest : UiLayoutAuditTests() {
    override val viewport = "compact 360x640"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.3f)
class UiAuditCompactPhoneLargeFontTest : UiLayoutAuditTests() {
    override val viewport = "compact 360x640, font 130%"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2.0f)
class UiAuditCompactPhoneMaxFontTest : UiLayoutAuditTests() {
    override val viewport = "compact 360x640, font 200%"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class UiAuditTallPhoneTest : UiLayoutAuditTests() {
    override val viewport = "tall 411x914"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi", fontScale = 1.5f)
class UiAuditTallPhoneLargeFontTest : UiLayoutAuditTests() {
    override val viewport = "tall 411x914, font 150%"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w914dp-h411dp-land-xxhdpi")
class UiAuditLandscapeTest : UiLayoutAuditTests() {
    override val viewport = "landscape 914x411"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w914dp-h411dp-land-xxhdpi", fontScale = 1.3f)
class UiAuditLandscapeLargeFontTest : UiLayoutAuditTests() {
    override val viewport = "landscape 914x411, font 130%"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w840dp-h1200dp-xhdpi")
class UiAuditTabletTest : UiLayoutAuditTests() {
    override val viewport = "tablet/foldable 840x1200"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h854dp-night-xxhdpi", fontScale = 1.15f)
class UiAuditDarkOemPhoneTest : UiLayoutAuditTests() {
    override val viewport = "OEM 384x854 dark, font 115%"
}
