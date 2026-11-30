/*
 * The actual Browse route and production factory reach only the explicit recovery boundary.
 */

package io.github.CMPUT301F26stderr.campsbridge.ui.administration

import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.CMPUT301F26stderr.campsbridge.di.AppRepositories
import io.github.CMPUT301F26stderr.campsbridge.di.AppServices
import io.github.CMPUT301F26stderr.campsbridge.di.adminBrowseViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.domain.maintenance.Maintenance
import io.github.CMPUT301F26stderr.campsbridge.domain.maintenance.PendingWork
import io.github.CMPUT301F26stderr.campsbridge.domain.maintenance.WorkSession
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeAccountRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeBookingRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeCampsiteRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeIdentityProvider
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeImageRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeLocalAppPreferences
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeLotteryRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeMessageRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeModerationRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeNotificationRepository
import io.github.CMPUT301F26stderr.campsbridge.testsupport.fakes.FakeReviewRepository
import io.github.CMPUT301F26stderr.campsbridge.ui.components.layout.AppScreen
import io.github.CMPUT301F26stderr.campsbridge.ui.theme.CampsbridgeTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** The actual Browse route and production factory reach only the explicit recovery boundary. */
class AdminMaintenanceFlowTest {
    @get:Rule val compose = createComposeRule()

    /** One request shows progress, retains failure and retries through the signed-in identity. */
    @Test fun browseRecoveryUsesTheProductionFactoryAndRetainsRetry() {
        val identity = FakeIdentityProvider()
        val photos = FakeImageRepository()
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        val repositories =
            object : AppRepositories {
                override val campsites = FakeCampsiteRepository()
                override val accounts = FakeAccountRepository()
                override val lotteries = FakeLotteryRepository()
                override val bookings = FakeBookingRepository()
                override val notifications = FakeNotificationRepository()
                override val messages = FakeMessageRepository()
                override val moderation = FakeModerationRepository()
                override val reviews = FakeReviewRepository()
                override val pendingWork = IdlePendingWork
                override val images = photos
                override val maintenance =
                    Maintenance { actor ->
                        calls += actor
                        if (calls.size == 1) {
                            gate.await()
                            throw IOException("offline")
                        }
                    }
            }
        val services = AppServices(repositories, identity, FakeLocalAppPreferences())
        compose.setContent {
            val factory = remember { adminBrowseViewModelFactory(services) }
            val model: AdminBrowseViewModel = viewModel(factory = factory)
            CampsbridgeTheme {
                AppScreen("Browse") {
                    AdminBrowseRoute(model, {}, {}, {})
                }
            }
        }
        compose.runOnIdle { assertEquals(0, identity.calls) }
        compose.onNodeWithText("Resume pending work").performClick()
        compose.onNodeWithText("Resuming pending work…").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("Profiles").performClick()
        compose.runOnIdle {
            assertEquals(listOf("account-1"), calls)
            gate.complete(Unit)
        }
        compose.onNodeWithText("Recovery stopped. Completed steps are saved.").assertIsDisplayed()
        compose.onNodeWithText("Retry pending work").performClick()
        compose.onNodeWithText("Recovery pass finished.").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf("account-1", "account-1"), calls)
            assertEquals(0, photos.replaceCalls + photos.deleteCalls)
        }
    }
}

/** Pending work that has nothing to do; this flow only exercises the explicit recovery boundary. */
private object IdlePendingWork : PendingWork {
    /**
     * Returns at once.
     * @param session Ignored.
     * @param onFailure Never called.
     */
    override suspend fun run(
        session: WorkSession,
        onFailure: (Exception) -> Unit,
    ) =
        Unit
}
