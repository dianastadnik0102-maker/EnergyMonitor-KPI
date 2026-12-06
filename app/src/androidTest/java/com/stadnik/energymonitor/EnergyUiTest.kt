package com.stadnik.energymonitor

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EnergyUiTest {

    @get:Rule
    val composeRule =
        createAndroidComposeRule<MainActivity>()

    // Перевіряємо запуск застосунку
    @Test
    fun applicationStarts() {
        composeRule.waitForIdle()

        composeRule.onRoot()
            .assertExists()
    }

    // Перевіряємо наявність полів введення
    @Test
    fun loginFieldsExist() {
        composeRule.waitForIdle()

        composeRule.onAllNodes(
            hasSetTextAction()
        ).assertCountEquals(2)
    }

    // Перевіряємо можливість введення даних
    @Test
    fun loginFieldsAcceptInput() {
        composeRule.waitForIdle()

        val fields = composeRule.onAllNodes(
            hasSetTextAction()
        )

        fields[0].performTextReplacement(
            "demo@energy.ua"
        )

        fields[1].performTextReplacement(
            "Energy123"
        )

        composeRule.waitForIdle()

        fields[0].assertExists()
        fields[1].assertExists()
    }
}