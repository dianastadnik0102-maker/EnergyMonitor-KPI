package com.stadnik.energymonitor

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NewModulesUiTest {
    @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

    // Вхід із демонстраційними даними та навігація до модуля.
    private fun openModule(name: String) {
        composeRule.onNodeWithText("Заповнити демо-дані").performScrollTo().performClick()
        composeRule.onNodeWithText("Увійти", substring = false).performScrollTo().performClick()
        composeRule.waitUntil(10000) {
            composeRule.onAllNodesWithText("Головне меню").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(name).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test fun dataFilesNavigationAndFilter() {
        openModule("CSV / JSON")
        composeRule.onNodeWithText("Імпортувати CSV / JSON").assertExists()
        composeRule.onNodeWithText("Експорт CSV").assertExists()
        composeRule.onNodeWithText("Експорт JSON").assertExists()
        composeRule.onNodeWithText("7 днів").performClick().assertIsSelected()
    }
    @Test fun mediaNavigation() {
        openModule("Фото та документи")
        composeRule.onNodeWithText("Додати фото / документи").assertExists()
        composeRule.onNodeWithText("Зробити фото").assertExists()
        composeRule.onNodeWithText("PDF", substring = false).performClick().assertIsSelected()
    }
    @Test fun pdfNavigation() {
        openModule("PDF-звіти")
        composeRule.onNodeWithText("Сформувати PDF").assertExists()
    }
}
