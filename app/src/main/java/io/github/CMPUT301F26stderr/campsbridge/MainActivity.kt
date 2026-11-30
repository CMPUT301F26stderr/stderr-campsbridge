/*
 * Hosts the production app's root session and navigation, retaining its ViewModels across recreation.
 */

package io.github.CMPUT301F26stderr.campsbridge

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import io.github.CMPUT301F26stderr.campsbridge.di.accountRemovalViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.adminBrowseViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.adminRemovalViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.announcementComposeViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.appViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.availabilityViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.bookingViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.campsiteDetailViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.campsiteEditViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.campsiteListViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.campsiteReviewsViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.campsiteSetupViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.collaboratingOwnersViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.conversationListViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.conversationViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.exploreViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.inboxViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.lotteryAllocationsEditViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.lotteryDetailViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.lotteryDetailsEditViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.lotteryListViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.lotterySetupViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.messageLogViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.notificationEntryViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.notificationLogViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.onboardingViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.profileViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.reservationDetailViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.reservationListViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.di.sentNotificationsViewModelFactory
import io.github.CMPUT301F26stderr.campsbridge.platform.ForegroundWorkRunner
import io.github.CMPUT301F26stderr.campsbridge.platform.notifications.AndroidNotificationPermission
import io.github.CMPUT301F26stderr.campsbridge.platform.notifications.bindNotificationEntries
import io.github.CMPUT301F26stderr.campsbridge.ui.app.AccountRemovalViewModel
import io.github.CMPUT301F26stderr.campsbridge.ui.app.AppRoot
import io.github.CMPUT301F26stderr.campsbridge.ui.app.AppViewModel
import io.github.CMPUT301F26stderr.campsbridge.ui.app.NotificationEntryViewModel
import io.github.CMPUT301F26stderr.campsbridge.ui.app.workSession
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Android host; session rules and persistence operations belong to injected ViewModels. */
class MainActivity : ComponentActivity() {
    /** Route requested by a demo link, cleared once navigation has opened it. Null unless built for a demo role. */
    private var demoRoute by mutableStateOf<String?>(null)

    /**
     * Retains the root model across recreation and hosts production navigation.
     * @param savedInstanceState Previously saved activity state.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val services = (application as CampsbridgeApplication).services
        val model = ViewModelProvider(this, appViewModelFactory(services))[AppViewModel::class.java]
        val entries =
            ViewModelProvider(this, notificationEntryViewModelFactory(services))[
                NotificationEntryViewModel::class.java,
            ]
        val removal =
            ViewModelProvider(
                this,
                accountRemovalViewModelFactory(services),
            )[AccountRemovalViewModel::class.java]
        bindNotificationEntries(entries::accept)
        if (BuildConfig.DEMO_EMAIL.isNotEmpty()) {
            demoRoute = demoRouteOf(intent)
            addOnNewIntentListener { incoming -> demoRouteOf(incoming)?.let { demoRoute = it } }
        }
        lifecycleScope.launch {
            ForegroundWorkRunner(services.foregroundWork) { failure ->
                Log.w("PendingWork", "Foreground persistence operation will retry", failure)
            }.run(
                model.state.map { it.workSession() },
                lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) },
            )
        }
        setContent {
            AppRoot(
                model,
                { id -> onboardingViewModelFactory(services, id) },
                { id -> profileViewModelFactory(services, id) },
                { id -> campsiteListViewModelFactory(services, id) },
                {
                    accountId,
                    id,
                    context,
                    ->
                    campsiteDetailViewModelFactory(services, accountId, id, context)
                },
                { accountId, id -> campsiteSetupViewModelFactory(services, accountId, id) },
                { accountId, id -> availabilityViewModelFactory(services, accountId, id) },
                { exploreViewModelFactory(services) },
                { ownerId, id -> lotterySetupViewModelFactory(services, ownerId, id) },
                {
                    accountId,
                    id,
                    context,
                    ->
                    lotteryDetailViewModelFactory(services, accountId, id, context)
                },
                {
                    accountId,
                    context,
                    campsiteId,
                    ->
                    lotteryListViewModelFactory(services, accountId, context, campsiteId)
                },
                {
                    accountId,
                    id,
                    context,
                    ->
                    reservationDetailViewModelFactory(services, accountId, id, context)
                },
                { accountId -> inboxViewModelFactory(services, accountId) },
                { accountId, lotteryId, campsiteId ->
                    bookingViewModelFactory(services, accountId, lotteryId, campsiteId)
                },
                { accountId, context, campsiteId ->
                    reservationListViewModelFactory(services, accountId, context, campsiteId)
                },
                { adminBrowseViewModelFactory(services) },
                { notificationLogViewModelFactory(services) },
                { messageLogViewModelFactory(services) },
                AndroidNotificationPermission(this@MainActivity),
                entries,
                conversationFactory = {
                    actorId,
                    id,
                    ->
                    conversationViewModelFactory(services, actorId, id)
                },
                accountRemoval = removal,
                sentFactory = { actorId -> sentNotificationsViewModelFactory(services, actorId) },
                conversationListFactory = { actorId, context ->
                    conversationListViewModelFactory(services, actorId, context)
                },
                reviewsFactory = {
                    actorId,
                    id,
                    workspace,
                    ->
                    campsiteReviewsViewModelFactory(services, actorId, id, workspace)
                },
                adminRemovalFactory = { id -> adminRemovalViewModelFactory(services, id) },
                campsiteEditFactory = { ownerId, id -> campsiteEditViewModelFactory(services, ownerId, id) },
                lotteryDetailsEditFactory = {
                    ownerId,
                    id,
                    ->
                    lotteryDetailsEditViewModelFactory(services, ownerId, id)
                },
                lotteryAllocationsEditFactory = {
                    ownerId,
                    id,
                    ->
                    lotteryAllocationsEditViewModelFactory(services, ownerId, id)
                },
                announcementComposeFactory = {
                    ownerId,
                    id,
                    ->
                    announcementComposeViewModelFactory(services, ownerId, id)
                },
                collaboratingOwnersFactory = {
                    actorId,
                    id,
                    ->
                    collaboratingOwnersViewModelFactory(services, actorId, id)
                },
                requestedDestination = demoRoute,
                onDestinationOpened = { demoRoute = null },
            )
        }
    }

    /**
     * Reads the app route from a demo link such as `campsbridge-demo://open?route=entrant%2Finbox`.
     * @param intent Launch or new intent to inspect.
     * @return The route, or null when the intent is not a demo link.
     */
    private fun demoRouteOf(intent: Intent?): String? =
        intent
            ?.data
            ?.takeIf { it.scheme == "campsbridge-demo" }
            ?.getQueryParameter("route")
            ?.takeIf { it.isNotBlank() }
}
