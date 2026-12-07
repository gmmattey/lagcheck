package com.lagcheck.android

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.lagcheck.android.ads.NativeAdSlot
import com.lagcheck.android.ads.NativeAdState
import org.junit.Rule
import org.junit.Test

class NativeAdSlotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun waitingSpaceIsStableWithoutAnAdLabelOrClickTarget() {
        rule.setContent {
            NativeAdSlot(NativeAdState.Loading, Modifier.testTag("pending-ad"))
        }
        rule.onNodeWithTag("pending-ad").assertHeightIsAtLeast(104.dp).assertHasNoClickAction()
        rule.onNodeWithText("Anúncio").assertDoesNotExist()
    }
}
