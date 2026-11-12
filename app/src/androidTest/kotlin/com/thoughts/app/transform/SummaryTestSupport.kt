package com.thoughts.app.transform

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.feature.ai.AiEntryPoint
import dagger.hilt.android.EntryPointAccessors

fun createSummaryComposeRule() = createAndroidComposeRule<SummaryTestActivity>()

fun summaryAiRepository() =
  EntryPointAccessors.fromApplication(
    InstrumentationRegistry.getInstrumentation().targetContext.applicationContext,
    AiEntryPoint::class.java,
  ).aiRepository()
