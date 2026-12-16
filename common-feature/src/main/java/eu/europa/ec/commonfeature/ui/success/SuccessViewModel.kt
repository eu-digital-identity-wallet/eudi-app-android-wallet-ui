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

package eu.europa.ec.commonfeature.ui.success

import android.net.Uri
import eu.europa.ec.businesslogic.extension.toUri
import eu.europa.ec.commonfeature.config.SuccessUIConfig
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.serializer.UiSerializer

data class State(
    val successConfig: SuccessUIConfig,
    val description: String,
) : ViewState

sealed class Event : ViewEvent {
    data class LanguageTagsChanged(val languageTags: String) : Event()
    data class ButtonClicked(val config: SuccessUIConfig.ButtonConfig) : Event()
    data object BackPressed : Event()
}

sealed class Effect : ViewSideEffect {
    sealed class Navigation : Effect() {
        data class SwitchScreen(
            val screenRoute: String,
            val popUpRoute: String?
        ) : Navigation()

        data class PopBackStackUpTo(
            val screenRoute: String,
            val inclusive: Boolean
        ) : Navigation()

        data object Pop : Navigation()

        data class DeepLink(
            val link: Uri,
            val routeToPop: String?
        ) : Navigation()
    }
}

class SuccessViewModel(
    private val uiSerializer: UiSerializer,
    private val resourceProvider: ResourceProvider,
    private val successConfig: String
) : MviViewModel<Event, State, Effect>() {

    private var displayLanguageTags = resourceProvider.getLocale().toLanguageTag()

    override fun setInitialState(): State {
        val config = uiSerializer.fromBase64(
            successConfig,
            SuccessUIConfig::class.java,
            SuccessUIConfig.Parser
        ) ?: throw RuntimeException("SuccessUIConfig:: is Missing or invalid")

        return State(
            successConfig = config,
            description = config.textElementsConfig.resolveDescription(
                resourceProvider,
                displayLanguageTags
            )
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.LanguageTagsChanged -> onLanguageTagsChanged(event.languageTags)

            is Event.ButtonClicked -> {
                doNavigation(event.config.navigation)
            }

            is Event.BackPressed -> {
                doNavigation(
                    viewState.value.successConfig.onBackScreenToNavigate
                )
            }
        }
    }

    private fun onLanguageTagsChanged(languageTags: String) {
        val tags = languageTags.ifEmpty { resourceProvider.getLocale().toLanguageTag() }
        if (displayLanguageTags == tags) return
        displayLanguageTags = tags

        setState {
            copy(
                description = successConfig.textElementsConfig
                    .resolveDescription(resourceProvider, tags)
            )
        }
    }

    private fun doNavigation(navigation: ConfigNavigation) {

        val navigationEffect: Effect.Navigation = when (val nav = navigation.navigationType) {
            is NavigationType.PopTo -> {
                Effect.Navigation.PopBackStackUpTo(
                    screenRoute = nav.screen.screenRoute,
                    inclusive = false
                )
            }

            is NavigationType.PushScreen -> {
                Effect.Navigation.SwitchScreen(
                    screenRoute = generateComposableNavigationLink(
                        screen = nav.screen,
                        arguments = generateComposableArguments(nav.arguments),
                    ),
                    popUpRoute = nav.popUpToScreen?.screenRoute
                )
            }

            is NavigationType.Deeplink -> Effect.Navigation.DeepLink(
                nav.link.toUri(),
                nav.routeToPop
            )

            is NavigationType.Pop, is NavigationType.Finish -> Effect.Navigation.Pop

            is NavigationType.PushRoute -> Effect.Navigation.SwitchScreen(
                nav.route,
                nav.popUpToRoute
            )
        }

        setEffect {
            navigationEffect
        }
    }
}