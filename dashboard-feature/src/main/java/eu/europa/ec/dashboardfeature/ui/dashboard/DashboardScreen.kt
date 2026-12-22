/*
 * Copyright (c) 2026 European Commission
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
 * Commission - subsequent versions of the EUPL (the "Licence"); You may not use this work
 * except in compliance with the Licence.
 *
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software distributed under
 * the Licence is distributed on an "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF
 * ANY KIND, either express or implied. See the Licence for the specific language
 * governing permissions and limitations under the Licence.
 */

package eu.europa.ec.dashboardfeature.ui.dashboard

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import eu.europa.ec.businesslogic.extension.getParcelableArrayListExtra
import eu.europa.ec.corelogic.model.RevokedDocumentDataDomain
import eu.europa.ec.corelogic.util.CoreActions
import eu.europa.ec.dashboardfeature.ui.component.BottomNavigationBar
import eu.europa.ec.dashboardfeature.ui.component.BottomNavigationItem
import eu.europa.ec.dashboardfeature.ui.dashboard.sidemenu.SideMenuScreen
import eu.europa.ec.dashboardfeature.ui.documents.list.DocumentsScreen
import eu.europa.ec.dashboardfeature.ui.documents.list.DocumentsViewModel
import eu.europa.ec.dashboardfeature.ui.home.HomeScreen
import eu.europa.ec.dashboardfeature.ui.home.HomeViewModel
import eu.europa.ec.dashboardfeature.ui.transactions.list.TransactionsScreen
import eu.europa.ec.dashboardfeature.ui.transactions.list.TransactionsViewModel
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.SystemBroadcastReceiver
import eu.europa.ec.uilogic.component.utils.LifecycleEffect
import eu.europa.ec.uilogic.component.wrap.BottomSheetTextDataUi
import eu.europa.ec.uilogic.component.wrap.BottomSheetWithOptionsList
import eu.europa.ec.uilogic.component.wrap.WrapModalBottomSheet
import eu.europa.ec.uilogic.component.wrap.rememberWrapModalBottomSheetState
import eu.europa.ec.uilogic.extension.finish
import eu.europa.ec.uilogic.extension.getPendingIntent
import eu.europa.ec.uilogic.extension.openAppSettings
import eu.europa.ec.uilogic.extension.openBleSettings
import eu.europa.ec.uilogic.extension.openIntentChooser
import eu.europa.ec.uilogic.extension.openUrl
import eu.europa.ec.uilogic.navigation.helper.handleDeepLinkAction
import eu.europa.ec.uilogic.navigation.helper.handleIntentAction
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardScreen(
    hostNavController: NavController,
    viewModel: DashboardViewModel,
    documentsViewModel: DocumentsViewModel,
    homeViewModel: HomeViewModel,
    transactionsViewModel: TransactionsViewModel,
) {
    val context = LocalContext.current

    val bottomNavigationController = rememberNavController()
    val state: State by viewModel.viewState.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val bottomSheetState = rememberWrapModalBottomSheetState()
    val sideMenuVisibility = remember { MutableTransitionState(state.isSideMenuVisible) }
    sideMenuVisibility.targetState = state.isSideMenuVisible

    Scaffold(
        bottomBar = { BottomNavigationBar(bottomNavigationController) }
    ) { padding ->
        val paddingValues = PaddingValues(
            bottom = padding.calculateBottomPadding()
        )

        DashboardTabs(
            navController = bottomNavigationController,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues),
            homeTab = {
                HomeScreen(
                    hostNavController,
                    homeViewModel,
                    onDashboardEventSent = { event ->
                        viewModel.setEvent(event)
                    }
                )
            },
            documentsTab = {
                DocumentsScreen(
                    hostNavController,
                    documentsViewModel,
                    isDashboardCovered = state.isBottomSheetOpen ||
                            state.isSideMenuVisible ||
                            !sideMenuVisibility.isIdle,
                    onDashboardEventSent = { event ->
                        viewModel.setEvent(event)
                    }
                )
            },
            transactionsTab = {
                TransactionsScreen(
                    hostNavController,
                    transactionsViewModel,
                    onDashboardEventSent = { event ->
                        viewModel.setEvent(event)
                    }
                )
            },
        )

        if (state.isBottomSheetOpen) {
            WrapModalBottomSheet(
                onDismissRequest = {
                    viewModel.setEvent(
                        Event.BottomSheet.UpdateBottomSheetState(
                            isOpen = false
                        )
                    )
                },
                sheetState = bottomSheetState
            ) {
                DashboardSheetContent(
                    state = state,
                    onEventSent = {
                        viewModel.setEvent(it)
                    }
                )
            }
        }
    }

    AnimatedVisibility(
        visibleState = sideMenuVisibility,
        modifier = Modifier.fillMaxSize(),
        enter = slideInHorizontally(initialOffsetX = { it }),
        exit = when (state.sideMenuAnimation) {
            SideMenuAnimation.SLIDE -> slideOutHorizontally(targetOffsetX = { it })
            SideMenuAnimation.FADE -> fadeOut(animationSpec = tween(state.menuAnimationDuration))
        }
    ) {
        SideMenuScreen(
            state = state,
            onEventSent = { event -> viewModel.setEvent(event) }
        )
    }

    LifecycleEffect(
        lifecycleOwner = LocalLifecycleOwner.current,
        lifecycleEvent = Lifecycle.Event.ON_RESUME
    ) {
        viewModel.setEvent(
            Event.Init(
                intent = context.getPendingIntent()
            )
        )
    }

    LaunchedEffect(Unit) {
        viewModel.effect.onEach { effect ->
            when (effect) {
                is Effect.Navigation -> handleNavigationEffect(effect, hostNavController, context)

                is Effect.CloseBottomSheet -> {
                    scope.launch {
                        bottomSheetState.hide()
                    }.invokeOnCompletion {
                        if (!bottomSheetState.isVisible) {
                            viewModel.setEvent(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
                        }
                    }
                }

                is Effect.ShowBottomSheet -> {
                    viewModel.setEvent(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
                }

                is Effect.ShareLogFile -> {
                    context.openIntentChooser(
                        effect.intent,
                        effect.chooserTitle
                    )
                }
            }
        }.collect()
    }

    SystemBroadcastReceiver(
        intentFilters = listOf(
            CoreActions.REVOCATION_WORK_MESSAGE_ACTION
        )
    ) { intent ->
        intent.getParcelableArrayListExtra<RevokedDocumentDataDomain>(
            action = CoreActions.REVOCATION_IDS_EXTRA
        )?.let {
            viewModel.setEvent(
                Event.DocumentRevocationNotificationReceived(it)
            )
        }
    }
}

/**
 * The tabs, which switch without a transition. During Navigation's default fade the tab being left
 * stayed on top, so a quick tap after switching reached it instead of the new tab.
 */
@Composable
internal fun DashboardTabs(
    navController: NavHostController,
    modifier: Modifier,
    homeTab: @Composable () -> Unit,
    documentsTab: @Composable () -> Unit,
    transactionsTab: @Composable () -> Unit,
) {
    NavHost(
        modifier = modifier,
        navController = navController,
        startDestination = BottomNavigationItem.Home.route,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
    ) {
        composable(BottomNavigationItem.Home.route) { entry ->
            DashboardTab(navController = navController, entry = entry, content = homeTab)
        }
        composable(BottomNavigationItem.Documents.route) { entry ->
            DashboardTab(navController = navController, entry = entry, content = documentsTab)
        }
        composable(BottomNavigationItem.Transactions.route) { entry ->
            DashboardTab(navController = navController, entry = entry, content = transactionsTab)
        }
    }
}

/**
 * Lets taps reach a tab only while it is the current one. A tab being left stays on screen until
 * the next frames are drawn, which on a slow device is long enough for a second tap to reach it.
 */
@Composable
private fun DashboardTab(
    navController: NavController,
    entry: NavBackStackEntry,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(navController, entry.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (navController.currentBackStackEntry?.id != entry.id) {
                            event.changes.forEach { change -> change.consume() }
                        }
                    }
                }
            }
    ) {
        content()
    }
}

private fun handleNavigationEffect(
    navigationEffect: Effect.Navigation,
    navController: NavController,
    context: Context,
) {
    when (navigationEffect) {
        is Effect.Navigation.Pop -> context.finish()
        is Effect.Navigation.SwitchScreen -> {
            navController.navigate(navigationEffect.screenRoute) {
                popUpTo(navigationEffect.popUpToScreenRoute) {
                    inclusive = navigationEffect.inclusive
                }
            }
        }

        is Effect.Navigation.OpenDeepLinkAction -> {
            handleDeepLinkAction(
                navController,
                navigationEffect.deepLinkUri,
                navigationEffect.arguments
            )
        }

        is Effect.Navigation.OpenIntentAction -> {
            handleIntentAction(
                navController = navController,
                action = navigationEffect.intentAction,
                arguments = navigationEffect.arguments,
            )
        }

        is Effect.Navigation.OnAppSettings -> context.openAppSettings()
        is Effect.Navigation.OnSystemSettings -> context.openBleSettings()
        is Effect.Navigation.OpenUrlExternally -> context.openUrl(uri = navigationEffect.url)
    }
}

@Composable
private fun DashboardSheetContent(
    state: State,
    onEventSent: (event: Event) -> Unit,
) {
    when (state.sheetContent) {
        is DashboardBottomSheetContent.DocumentRevocation -> {
            val languageTags = LocalConfiguration.current.locales.toLanguageTags()
            LaunchedEffect(languageTags) {
                onEventSent(Event.BottomSheet.DocumentRevocation.LanguageTagsChanged(languageTags))
            }

            BottomSheetWithOptionsList(
                textData = BottomSheetTextDataUi(
                    title = stringResource(
                        id = R.string.dashboard_bottom_sheet_revoked_document_dialog_title
                    ),
                    message = stringResource(
                        id = R.string.dashboard_bottom_sheet_revoked_document_dialog_subtitle
                    ),
                ),
                options = state.revokedDocumentOptions,
                onEventSent = onEventSent,
            )
        }
    }
}