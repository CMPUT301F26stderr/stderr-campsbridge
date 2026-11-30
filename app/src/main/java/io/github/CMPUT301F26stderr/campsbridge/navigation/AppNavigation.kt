/*
 * Hosts implemented destinations. The root keys this graph by account identity.
 */

package io.github.CMPUT301F26stderr.campsbridge.navigation

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.CMPUT301F26stderr.campsbridge.R
import io.github.CMPUT301F26stderr.campsbridge.domain.account.Role
import io.github.CMPUT301F26stderr.campsbridge.platform.notifications.NotificationEntry
import io.github.CMPUT301F26stderr.campsbridge.platform.notifications.NotificationPermission
import io.github.CMPUT301F26stderr.campsbridge.platform.qr.createCampsiteQrBitmap
import io.github.CMPUT301F26stderr.campsbridge.ui.app.NotificationEntryUiState
import io.github.CMPUT301F26stderr.campsbridge.ui.app.SessionState
import io.github.CMPUT301F26stderr.campsbridge.ui.app.WorkspaceNavigation
import io.github.CMPUT301F26stderr.campsbridge.ui.app.WorkspaceNavigationItem
import io.github.CMPUT301F26stderr.campsbridge.ui.campsites.CampsiteDetailContext
import io.github.CMPUT301F26stderr.campsbridge.ui.lotteries.LotteryContext
import io.github.CMPUT301F26stderr.campsbridge.ui.reservations.ReservationContext
import java.util.Locale

/**
 * Hosts implemented destinations. The root keys this graph by account identity.
 * @param profileFactory Dependencies for the existing-profile destination.
 * @param state Ready session; workspace is distinct from granted capabilities.
 * @param onSelectWorkspace Root-owned capability-limited selection.
 * @param campsiteListFactory Owner inventory dependencies.
 * @param campsiteDetailFactory Saved reader dependencies keyed by identity/context.
 * @param availabilityFactory Dependencies for an independent saved-campsite inventory editor.
 * @param campsiteSetupFactory Local editor dependencies for a new/saved draft.
 * @param exploreFactory Discovery/filter dependencies for the current account.
 * @param lotterySetupFactory New/saved lottery-setup dependencies for the current owner.
 * @param lotteryDetailFactory Saved owner-reader dependencies.
 * @param lotteryListFactory Owner inventory dependencies keyed by optional campsite filter.
 * @param reservationDetailFactory Saved aggregate dependencies keyed by ID/context.
 * @param inboxFactory One account receipt owner shared by both workspace primaries.
 * @param sentFactory Independent read-only sender history for the same account.
 * @param bookingFactory One actual winner wizard keyed by saved lottery and campsite IDs.
 * @param reservationListFactory Active-list dependencies keyed by actor context and filter.
 * @param adminBrowseFactory All-record read dependencies with explicitly pending predicates.
 * @param notificationLogFactory Read-only all-event and selected-content dependencies.
 * @param messageLogFactory Read-only saved-message and descriptive context dependencies.
 * @param notificationPermission Host-owned Android inspection/settings dependency.
 * @param notificationEntry Immutable root tap outcome; receipt arrival never sets it.
 * @param onRetryNotificationEntry Explicit event/context retry.
 * @param onDismissNotificationEntry Retires the pending root tap.
 * @param onConsumeNotificationEntry Acknowledges an actually opened saved target.
 * @param modifier Host layout; child screens own their own insets.
 * @param requestedDestination Optional host-owned saved-record handoff.
 * @param onDestinationOpened Acknowledges the opened handoff.
 * @param onDeleteProfile Requests root-owned confirmation for the current account.
 * @param conversationFactory Saved participant conversation dependencies.
 * @param reviewsFactory Saved feedback dependencies for each workspace.
 * @param campsiteEditFactory Dependencies for saved listing details and independent photos.
 * @param lotteryDetailsEditFactory Saved organizer details dependencies.
 * @param lotteryAllocationsEditFactory Saved owned-set editor dependencies.
 * @param announcementComposeFactory Saved announcement composition dependencies.
 * @param collaboratingOwnersFactory Saved organizer membership-picker dependencies.
 * @param conversationListFactory Participant conversation list per workspace.
 * @param createQrBitmap Native QR generation for the saved child route.
 */
@Composable
fun AppNavigation(
    profileFactory: ViewModelProvider.Factory,
    state: SessionState.Ready,
    onSelectWorkspace: (Role) -> Unit,
    campsiteListFactory: ViewModelProvider.Factory,
    campsiteDetailFactory: (String, CampsiteDetailContext) -> ViewModelProvider.Factory,
    campsiteSetupFactory: (String?) -> ViewModelProvider.Factory,
    availabilityFactory: (String) -> ViewModelProvider.Factory,
    exploreFactory: ViewModelProvider.Factory,
    lotterySetupFactory: (String?) -> ViewModelProvider.Factory,
    lotteryDetailFactory: (String, LotteryContext) -> ViewModelProvider.Factory,
    lotteryListFactory: (LotteryContext, String?) -> ViewModelProvider.Factory,
    reservationDetailFactory: (String, ReservationContext) -> ViewModelProvider.Factory,
    inboxFactory: ViewModelProvider.Factory,
    bookingFactory: (String, String) -> ViewModelProvider.Factory,
    reservationListFactory: (ReservationContext, String?) -> ViewModelProvider.Factory,
    adminBrowseFactory: ViewModelProvider.Factory,
    notificationLogFactory: ViewModelProvider.Factory,
    messageLogFactory: ViewModelProvider.Factory,
    notificationPermission: NotificationPermission,
    notificationEntry: NotificationEntryUiState,
    onRetryNotificationEntry: () -> Unit,
    onDismissNotificationEntry: () -> Unit,
    onConsumeNotificationEntry: (NotificationEntry) -> Unit,
    modifier: Modifier = Modifier,
    requestedDestination: String? = null,
    onDestinationOpened: () -> Unit = {},
    onDeleteProfile: () -> Unit,
    conversationFactory: (String) -> ViewModelProvider.Factory,
    reviewsFactory: (String, Role) -> ViewModelProvider.Factory,
    campsiteEditFactory: (String) -> ViewModelProvider.Factory,
    adminRemovalFactory: ViewModelProvider.Factory? = null,
    lotteryDetailsEditFactory: ((String) -> ViewModelProvider.Factory)? = null,
    lotteryAllocationsEditFactory: ((String) -> ViewModelProvider.Factory)? = null,
    announcementComposeFactory: ((String) -> ViewModelProvider.Factory)? = null,
    collaboratingOwnersFactory: ((String) -> ViewModelProvider.Factory)? = null,
    sentFactory: ViewModelProvider.Factory? = null,
    conversationListFactory: ((ReservationContext) -> ViewModelProvider.Factory)? = null,
    createQrBitmap: (String) -> Bitmap = ::createCampsiteQrBitmap,
) {
    val controller = rememberNavController()
    val initialWorkspace = remember { state.workspace }
    var selectedPrimaries by rememberSaveable { mutableStateOf(mapOf<String, String>()) }
    val ownerItems =
        listOf(
            WorkspaceNavigationItem(
                AppDestination.ownerCampsites(),
                stringResource(R.string.campsites),
                Icons.Default.Home,
                unselectedIcon = Icons.Outlined.Home,
            ),
            WorkspaceNavigationItem(
                AppDestination.OWNER_LOTTERIES,
                stringResource(R.string.lotteries),
                Icons.Default.DateRange,
                unselectedIcon = Icons.Outlined.DateRange,
            ),
            WorkspaceNavigationItem(
                AppDestination.reservations(ReservationContext.OWNER),
                stringResource(R.string.reservations_title),
                Icons.Default.CheckCircle,
                unselectedIcon = Icons.Outlined.CheckCircle,
            ),
            WorkspaceNavigationItem(
                AppDestination.inbox(Role.OWNER),
                stringResource(R.string.inbox_title),
                Icons.Default.Notifications,
                unselectedIcon = Icons.Outlined.Notifications,
            ),
            WorkspaceNavigationItem(
                AppDestination.profileGraph(Role.OWNER),
                stringResource(R.string.profile_title),
                Icons.Default.Person,
                unselectedIcon = Icons.Outlined.Person,
            ),
        )
    val entrantItems =
        listOf(
            WorkspaceNavigationItem(
                AppDestination.EXPLORE,
                stringResource(R.string.discovery_title),
                Icons.Default.Home,
                unselectedIcon = Icons.Outlined.Home,
            ),
            WorkspaceNavigationItem(
                AppDestination.ENTRANT_LOTTERIES,
                stringResource(R.string.lotteries),
                Icons.Default.DateRange,
                unselectedIcon = Icons.Outlined.DateRange,
            ),
            WorkspaceNavigationItem(
                AppDestination.reservations(ReservationContext.ENTRANT),
                stringResource(R.string.reservations_title),
                Icons.Default.CheckCircle,
                unselectedIcon = Icons.Outlined.CheckCircle,
            ),
            WorkspaceNavigationItem(
                AppDestination.inbox(Role.ENTRANT),
                stringResource(R.string.inbox_title),
                Icons.Default.Notifications,
                unselectedIcon = Icons.Outlined.Notifications,
            ),
            WorkspaceNavigationItem(
                AppDestination.profileGraph(Role.ENTRANT),
                stringResource(R.string.profile_title),
                Icons.Default.Person,
                unselectedIcon = Icons.Outlined.Person,
            ),
        )
    val adminItems =
        listOf(
            WorkspaceNavigationItem(
                AppDestination.ADMIN_BROWSE,
                stringResource(R.string.admin_browse),
                Icons.Default.Home,
                unselectedIcon = Icons.Outlined.Home,
            ),
            WorkspaceNavigationItem(
                AppDestination.ADMIN_LOGS,
                stringResource(R.string.admin_logs),
                Icons.Default.Notifications,
                unselectedIcon = Icons.Outlined.Notifications,
            ),
            WorkspaceNavigationItem(
                AppDestination.profileGraph(Role.ADMIN),
                stringResource(R.string.profile_title),
                Icons.Default.Person,
                unselectedIcon = Icons.Outlined.Person,
            ),
        )
    val selectedItems =
        when (state.workspace) {
            Role.OWNER -> ownerItems
            Role.ENTRANT -> entrantItems
            Role.ADMIN -> adminItems
        }
    val immediateTransition = remember { mutableStateOf<Pair<String, String>?>(null) }
    val entry by controller.currentBackStackEntryAsState()
    val currentPrimary =
        (ownerItems + entrantItems + adminItems).firstOrNull {
            isPrimaryDestination(it, entry?.destination)
        }
    val visibleItems =
        listOf(ownerItems, entrantItems, adminItems)
            .firstOrNull {
                currentPrimary in it
            }.orEmpty()

    /** Switches tabs without treating them as a deeper page.
     * @param destination Primary route to open or restore.
     */
    fun openPrimary(destination: String) {
        val source = controller.currentBackStackEntry?.id
        controller.navigate(destination) {
            popUpTo(controller.graph.id) { saveState = true }
            restoreState = true
            launchSingleTop = true
        }
        immediateTransition.value =
            source?.let { from ->
                controller.currentBackStackEntry?.id?.let { to -> from to to }
            }
    }
    val selectPrimary: (String) -> Unit = { destination ->
        if (selectedItems.any { it.id == destination }) {
            selectedPrimaries = selectedPrimaries + (state.workspace.name to destination)
            if (controller.currentDestination?.hierarchy?.none { it.route == destination } ==
                true
            ) {
                openPrimary(destination)
            }
        }
    }

    /** Opens the retained primary for a confirmed workspace after any editor-owned handoff.
     * @param workspace Root-confirmed capability selection.
     */
    fun openWorkspace(workspace: Role) {
        val prefix = workspace.name.lowercase(Locale.ROOT) + "/"
        if (controller.currentBackStackEntry?.destination?.hierarchy?.none {
                it.route?.startsWith(prefix) ==
                    true
            } ==
            true
        ) {
            openPrimary(selectedPrimaries[workspace.name] ?: defaultPrimary(workspace))
        }
    }
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            currentPrimary?.let { selected ->
                WorkspaceNavigation(visibleItems, selected.id, selectPrimary, Modifier.imePadding())
            }
        },
    ) { padding ->
        AppNavHost(
            controller,
            defaultPrimary(initialWorkspace),
            Modifier.padding(padding).consumeWindowInsets(padding),
            immediateTransition,
        ) {
            administrationGraph(
                controller,
                state,
                onSelectWorkspace,
                adminBrowseFactory,
                adminRemovalFactory,
                onDeleteProfile,
            )
            notificationLogGraph(
                controller,
                state,
                onSelectWorkspace,
                notificationLogFactory,
                messageLogFactory,
            )
            lotterySetupGraph(controller, lotterySetupFactory)
            lotteryDetailsEditFactory?.let { lotteryDetailsEditGraph(controller, it) }
            lotteryAllocationsEditFactory?.let { lotteryAllocationsEditGraph(controller, it) }
            announcementComposeFactory?.let { announcementGraph(controller, it) }
            collaboratingOwnersFactory?.let { collaboratingOwnersGraph(controller, it) }
            inboxGraph(
                controller,
                state,
                onSelectWorkspace,
                inboxFactory,
                sentFactory,
                conversationListFactory,
            )
            conversationGraph(controller, conversationFactory)
            reservationGraph(controller, onConversation = { id, context ->
                controller.navigate(AppDestination.conversation(id, context)) { launchSingleTop = true }
            }, factory = reservationDetailFactory)
            reservationListGraph(
                controller,
                state,
                onSelectWorkspace,
                reservationListFactory,
            )
            bookingGraph(controller, bookingFactory)
            lotteryDetailGraph(controller, lotteryDetailFactory, onReservation = { id ->
                controller.navigate(AppDestination.reservationDetail(id, ReservationContext.ENTRANT)) {
                    launchSingleTop =
                        true
                }
            }, onBooking = { lotteryId, campsiteId ->
                controller.navigate(AppDestination.booking(lotteryId, campsiteId)) {
                    launchSingleTop =
                        true
                }
            }, onCampsite = { campsiteId, context, ownerId ->
                val workspace = if (context == LotteryContext.OWNER) Role.OWNER else Role.ENTRANT
                val presentation =
                    if (context == LotteryContext.OWNER && ownerId == state.account.id) {
                        CampsiteDetailContext.PREVIEW
                    } else {
                        CampsiteDetailContext.VIEW
                    }
                controller.navigate(
                    "${AppDestination.campsiteGraph(workspace, campsiteId, presentation)}/availability",
                ) {
                    launchSingleTop = true
                }
            })
            lotteryListGraph(
                controller,
                state,
                onSelectWorkspace,
                lotteryListFactory,
            )
            for (workspace in Role.entries) {
                profileGraph(
                    controller,
                    workspace,
                    state,
                    onSelectWorkspace,
                    profileFactory,
                    { openWorkspace(Role.OWNER) },
                    notificationPermission,
                    onDeleteProfile,
                )
            }
            campsiteReadGraph(
                controller,
                Role.ADMIN,
                CampsiteDetailContext.INSPECT,
                campsiteDetailFactory,
                reviewsFactory,
                removalFactory = adminRemovalFactory,
                session = state,
                onRequestRootRemoval = onDeleteProfile,
            )
            discoveryGraph(
                controller,
                state,
                onSelectWorkspace,
                exploreFactory,
                campsiteDetailFactory,
                reviewsFactory,
            )
            campsiteGraph(
                controller,
                state,
                onSelectWorkspace,
                campsiteListFactory,
                campsiteDetailFactory,
                campsiteSetupFactory,
                availabilityFactory,
                campsiteEditFactory,
                createQrBitmap,
                reviewsFactory,
            )
        }
    }
    LaunchedEffect(requestedDestination) {
        requestedDestination?.let { destination ->
            // Opens on top of the start screen so each handoff lands the same way, even on a primary tab
            // already in the stack, and Back still has somewhere to go. A route this account cannot open is
            // ignored rather than crashing the app.
            try {
                controller.navigate(destination) {
                    popUpTo(controller.graph.findStartDestination().id)
                    launchSingleTop = true
                }
            } catch (unknown: IllegalArgumentException) {
                Log.w("AppNavigation", "Ignored unknown destination $destination", unknown)
            }
            onDestinationOpened()
        }
    }
    NotificationLogSelectionBinding(controller, notificationLogFactory)
    NotificationEntryNavigation(
        controller,
        state,
        notificationEntry,
        onSelectWorkspace,
        onOpenInbox = { workspace ->
            val inbox = AppDestination.inbox(workspace)
            controller.navigate(inbox) {
                popUpTo(controller.graph.id) { saveState = true }
                launchSingleTop = true
            }
        },
        onRetryNotificationEntry,
        onDismissNotificationEntry,
        onConsumeNotificationEntry,
    )
    LaunchedEffect(state.workspace, state.isSelectingWorkspace, notificationEntry) {
        if (state.isSelectingWorkspace || notificationEntry is NotificationEntryUiState.Ready) {
            return@LaunchedEffect
        }
        // The introduction consumes its request and removes itself before saving the old stack.
        val hostingIntroduction =
            Role.entries.any {
                controller.currentDestination?.route ==
                    AppDestination.ownerIntroduction(it)
            }
        if (state.workspace == Role.OWNER && hostingIntroduction) return@LaunchedEffect
        openWorkspace(state.workspace)
    }
}

/** Selects a real default only when the workspace has no saved primary selection.
 * @param workspace Confirmed selected workspace.
 */
private fun defaultPrimary(workspace: Role): String =
    when (workspace) {
        Role.OWNER -> AppDestination.ownerCampsites()
        Role.ENTRANT -> AppDestination.EXPLORE
        Role.ADMIN -> AppDestination.ADMIN_BROWSE
    }

/** Shows navigation on primary content, including the start page of a primary graph.
 * @param item Registered top-level destination.
 * @param destination Currently displayed page.
 */
private fun isPrimaryDestination(
    item: WorkspaceNavigationItem,
    destination: NavDestination?,
): Boolean {
    val root = destination?.hierarchy?.firstOrNull { it.route == item.id } ?: return false
    return root == destination || (root is NavGraph && root.findStartDestination().id == destination.id)
}
