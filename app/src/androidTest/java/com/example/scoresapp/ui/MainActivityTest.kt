package com.example.scoresapp.ui

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.Matchers.anyOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Espresso UI tests. They need a device or emulator (`connectedDebugAndroidTest`); the
 * project still compiles them on a machine without one.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @get:Rule
    val rule = ActivityScenarioRule(MainActivity::class.java)

    @Test
    fun allThreeTabsAreVisible() {
        onView(withText("Results")).check(matches(isDisplayed()))
        onView(withText("Upcoming")).check(matches(isDisplayed()))
        onView(withText("Assistant")).check(matches(isDisplayed()))
    }

    @Test
    fun theTopBarShowsTheCurrentMode() {
        onView(anyOf(withText("Admin mode"), withText("Regular user mode")))
            .check(matches(isDisplayed()))
    }

    @Test
    fun assistantTabShowsTheIntroCard() {
        onView(withText("Assistant")).perform(click())

        onView(withText("Your match assistant")).check(matches(isDisplayed()))
    }

    @Test
    fun aFlutterImportOpensTheConfirmationDialog() {
        val kickoff = System.currentTimeMillis() + 24L * 60 * 60 * 1000
        val intent = Intent(
            ApplicationProvider.getApplicationContext(),
            MainActivity::class.java
        ).apply {
            action = FlutterBridge.ACTION_IMPORT_MATCH
            putExtra(FlutterBridge.EXTRA_HOME_TEAM, "Flutter United")
            putExtra(FlutterBridge.EXTRA_AWAY_TEAM, "Dart City")
            putExtra(FlutterBridge.EXTRA_KICKOFF, kickoff)
            putExtra(FlutterBridge.EXTRA_HOME_SCORE, FlutterBridge.NO_SCORE)
            putExtra(FlutterBridge.EXTRA_AWAY_SCORE, FlutterBridge.NO_SCORE)
        }

        ActivityScenario.launch<MainActivity>(intent).use {
            onView(withText("Match from Flutter")).check(matches(isDisplayed()))
            onView(withText("Add to Scores")).check(matches(isDisplayed()))
        }
    }
}
