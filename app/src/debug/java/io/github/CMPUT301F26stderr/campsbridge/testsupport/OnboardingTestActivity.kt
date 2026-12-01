/*
 * Hosts production onboarding with local fakes for instrumented tests that recreate the activity.
 */

package io.github.CMPUT301F26stderr.campsbridge.testsupport

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.navigation.OnboardingNavigation
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeAccountRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeLocalAppPreferences
import io.github.CMPUT301F26stderr.campsbridge.ui.onboarding.OnboardingViewModel
import io.github.CMPUT301F26stderr.campsbridge.ui.theme.CampsbridgeTheme

/** Test host whose content is rebuilt on recreation, unlike content set by a Compose test rule. */
class OnboardingTestActivity : ComponentActivity() {
    /**
     * Shows onboarding backed by fakes; name parsing is left out so input stays as typed.
     * @param savedInstanceState Previous Android activity state.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val factory =
            viewModelFactory {
                initializer {
                    OnboardingViewModel(
                        "test",
                        FakeAccountRepository(),
                        FakeLocalAppPreferences(),
                        createSavedStateHandle(),
                        parseName = null,
                    )
                }
            }
        setContent { CampsbridgeTheme { OnboardingNavigation(factory) } }
    }
}
