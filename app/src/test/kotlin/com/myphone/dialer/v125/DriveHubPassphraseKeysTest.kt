package com.myphone.dialer.v125

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupNudgeStatus
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.ui.components.GoogleDriveBackupHubDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Backup passphrase: the keyboard's Next goes to "Confirm passphrase", Done closes the keyboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class DriveHubPassphraseKeysTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun nextMovesToConfirm_doneLeavesTheFields() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                GoogleDriveBackupHubDialog(
                    inventory = VaultInventorySnapshot(countsByCategory = mapOf(VaultBackupCategory.APP_SETTINGS to 1)),
                    backupStatus = VaultBackupNudgeStatus(shouldNudge = false, daysSinceLastBackup = 1, statusLabel = "Backed up 1d ago"),
                    onBackUpToGoogleDrive = { _, _ -> },
                    onSaveViaSaf = { _, _ -> },
                    onRestoreFromDriveOrFiles = {},
                    onDismiss = {},
                )
            }
        }
        val passphrase = composeRule.onNodeWithTag("drive_hub_passphrase_input").performScrollTo()
        passphrase.performClick()
        passphrase.performTextInput("correct horse")
        passphrase.performImeAction()
        composeRule.onNodeWithTag("drive_hub_confirm_input").assertIsFocused()

        composeRule.onNodeWithTag("drive_hub_confirm_input").performImeAction()
        composeRule.onNodeWithTag("drive_hub_confirm_input").assertIsNotFocused()
        composeRule.onNodeWithTag("drive_hub_passphrase_input").assertIsNotFocused()
    }

    /** The emulator test (Maestro) presses the Enter key; on a single-line field it acts as Next / Done. */
    @Test
    fun hardwareEnter_actsAsNextThenDone() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                GoogleDriveBackupHubDialog(
                    inventory = VaultInventorySnapshot(countsByCategory = mapOf(VaultBackupCategory.APP_SETTINGS to 1)),
                    backupStatus = VaultBackupNudgeStatus(shouldNudge = false, daysSinceLastBackup = 1, statusLabel = "Backed up 1d ago"),
                    onBackUpToGoogleDrive = { _, _ -> },
                    onSaveViaSaf = { _, _ -> },
                    onRestoreFromDriveOrFiles = {},
                    onDismiss = {},
                )
            }
        }
        val passphrase = composeRule.onNodeWithTag("drive_hub_passphrase_input").performScrollTo()
        passphrase.performClick()
        passphrase.performTextInput("short")
        passphrase.performKeyInput { pressKey(Key.Enter) }
        composeRule.onNodeWithTag("drive_hub_confirm_input").assertIsFocused()
        composeRule.onNodeWithTag("drive_hub_confirm_input").performKeyInput { pressKey(Key.Enter) }
        composeRule.onNodeWithTag("drive_hub_confirm_input").assertIsNotFocused()
        composeRule.onNodeWithTag("drive_hub_validation_error").performScrollTo().assertExists()
    }
}
