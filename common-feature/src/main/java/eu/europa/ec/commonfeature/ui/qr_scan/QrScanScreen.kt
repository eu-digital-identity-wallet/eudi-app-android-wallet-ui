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

package eu.europa.ec.commonfeature.ui.qr_scan

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import eu.europa.ec.commonfeature.ui.qr_scan.component.QrCodeAnalyzer
import eu.europa.ec.commonfeature.ui.qr_scan.component.qrBorderCanvas
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ErrorInfo
import eu.europa.ec.uilogic.component.content.ContentScreen
import eu.europa.ec.uilogic.component.content.ContentTitle
import eu.europa.ec.uilogic.component.content.ScreenNavigateAction
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.SIZE_100
import eu.europa.ec.uilogic.component.utils.SIZE_EXTRA_SMALL
import eu.europa.ec.uilogic.component.utils.SIZE_LARGE
import eu.europa.ec.uilogic.component.utils.SPACING_LARGE
import eu.europa.ec.uilogic.component.utils.SPACING_SMALL
import eu.europa.ec.uilogic.component.utils.screenWidthInDp
import eu.europa.ec.uilogic.component.wrap.WrapCard
import eu.europa.ec.uilogic.component.wrap.WrapIcon
import eu.europa.ec.uilogic.extension.openAppSettings
import eu.europa.ec.uilogic.extension.paddingFrom
import eu.europa.ec.uilogic.extension.throttledClickable
import eu.europa.ec.uilogic.navigation.CommonScreens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.Executors

@Composable
fun QrScanScreen(
    navController: NavController,
    viewModel: QrScanViewModel
) {
    val state: State by viewModel.viewState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    ContentScreen(
        isLoading = false,
        navigatableAction = ScreenNavigateAction.BACKABLE,
        onBack = { viewModel.setEvent(Event.GoBack) },
    ) { paddingValues ->
        Content(
            context = context,
            state = state,
            effectFlow = viewModel.effect,
            onEventSend = { viewModel.setEvent(it) },
            onNavigationRequested = { navigationEffect ->
                handleNavigationEffect(context, navigationEffect, navController)
            },
            paddingValues = paddingValues,
        )
    }
}

private fun handleNavigationEffect(
    context: Context,
    navigationEffect: Effect.Navigation,
    navController: NavController
) {
    when (navigationEffect) {
        is Effect.Navigation.SwitchScreen -> {
            navController.navigate(navigationEffect.screenRoute) {
                popUpTo(CommonScreens.QrScan.screenRoute) {
                    inclusive = true
                }
            }
        }

        is Effect.Navigation.Pop -> {
            navController.popBackStack()
        }

        is Effect.Navigation.GoToAppSettings -> context.openAppSettings()
    }
}

@Composable
private fun Content(
    context: Context,
    state: State,
    effectFlow: Flow<Effect>,
    onEventSend: (Event) -> Unit,
    onNavigationRequested: (navigationEffect: Effect.Navigation) -> Unit,
    paddingValues: PaddingValues,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .paddingFrom(paddingValues, bottom = false, start = false, end = false),
        verticalArrangement = Arrangement.spacedBy(SPACING_LARGE.dp)
    ) {
        ContentTitle(
            modifier = Modifier
                .fillMaxWidth()
                .paddingFrom(paddingValues, bottom = false, top = false),
            title = state.qrScannedConfig.title,
            subtitle = state.qrScannedConfig.subTitle,
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            OpenCamera(
                hasCameraPermission = state.hasCameraPermission,
                hasCameraFailed = state.hasCameraFailed,
                shouldShowPermissionRational = state.shouldShowPermissionRational,
                onEventSend = onEventSend,
                onQrScanned = { qrCode ->
                    onEventSend(Event.OnQrScanned(context = context, resultQr = qrCode))
                }
            )

            AnimatedInformativeText(state = state, paddingValues = paddingValues)
        }
    }

    LaunchedEffect(Unit) {
        effectFlow.onEach { effect ->
            when (effect) {
                is Effect.Navigation -> onNavigationRequested(effect)
            }
        }.collect()
    }
}

@Composable
private fun AnimatedInformativeText(state: State, paddingValues: PaddingValues) {
    AnimatedVisibility(visible = state.showInformativeText) {
        Box(
            modifier = Modifier.padding(
                paddingValues.calculateBottomPadding()
            )
        ) {
            InformativeText(text = state.informativeText)
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
internal fun OpenCamera(
    hasCameraPermission: Boolean,
    hasCameraFailed: Boolean,
    shouldShowPermissionRational: Boolean,
    onEventSend: (Event) -> Unit,
    onQrScanned: (String) -> Unit,
) {
    val scannerAreaSize = screenWidthInDp(true) - SIZE_100.dp

    val permissionState = rememberPermissionState(
        permission = android.Manifest.permission.CAMERA,
        onPermissionResult = { isGranted ->
            if (!isGranted) {
                onEventSend(Event.ShowPermissionRational)
            }
        }
    )
    LaunchedEffect(permissionState.status) {
        when {
            permissionState.status.isGranted -> onEventSend(Event.CameraAccessGranted)
            permissionState.status.shouldShowRationale -> onEventSend(Event.ShowPermissionRational)
            else -> permissionState.launchPermissionRequest()
        }
    }

    // The space the Camera is going to occupy.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                color = Color.Black,
            ),
        contentAlignment = Alignment.Center
    ) {
        if (hasCameraPermission) {

            // The Camera.
            CameraView(
                onEventSend = onEventSend,
                onQrScanned = onQrScanned
            )

            if (hasCameraFailed) {
                ErrorInfo(
                    modifier = Modifier.padding(horizontal = SPACING_LARGE.dp),
                    informativeText = stringResource(id = R.string.qr_scan_camera_unavailable),
                    contentColor = Color.White,
                    isIconEnabled = true,
                )
            }
        } else if (shouldShowPermissionRational) {
            ErrorInfo(
                modifier = Modifier.throttledClickable { onEventSend(Event.GoToAppSettings) },
                informativeText = stringResource(id = R.string.qr_scan_permission_not_granted),
                contentColor = Color.White,
                isIconEnabled = true,
            )
        }

        // Draw indicators.
        Canvas(
            modifier = Modifier.size(scannerAreaSize)
        ) {
            qrBorderCanvas(
                borderColor = Color.White,
                curve = 0.dp,
                strokeWidth = SIZE_EXTRA_SMALL.dp,
                capSize = SIZE_LARGE.dp,
                gapAngle = SIZE_EXTRA_SMALL,
                cap = StrokeCap.Square
            )
        }
    }
}

/**
 * Shows the camera and passes on the QR codes it reads. The camera starts without blocking the
 * screen. It can fail while it starts or later, for example when a policy of the device turns it
 * off, so its state is followed too. A camera that another app was using opens by itself once it is
 * free, which ends the failure.
 */
@Composable
private fun CameraView(
    onEventSend: (Event) -> Unit,
    onQrScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember(context) {
        PreviewView(context)
    }
    val analysisExecutor = remember {
        Executors.newSingleThreadExecutor()
    }
    val mainExecutor = remember(context) {
        ContextCompat.getMainExecutor(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(previewView, lifecycleOwner) {
        val preview = Preview.Builder().build()
        preview.surfaceProvider = previewView.surfaceProvider

        val selector = CameraSelector.Builder()
            .requireLensFacing(CameraSelector.LENS_FACING_BACK)
            .build()

        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        imageAnalysis.setAnalyzer(
            analysisExecutor,
            QrCodeAnalyzer { result ->
                mainExecutor.execute {
                    onQrScanned(result)
                }
            }
        )

        try {
            val camera = ProcessCameraProvider.awaitInstance(context).bindToLifecycle(
                lifecycleOwner,
                selector,
                preview,
                imageAnalysis
            )
            camera.cameraInfo.cameraState.observe(lifecycleOwner) { cameraState ->
                val error = cameraState.error
                if (error != null) {
                    onEventSend(
                        Event.CameraFailed(
                            error.cause ?: IllegalStateException("Camera error ${error.code}")
                        )
                    )
                } else if (cameraState.type == CameraState.Type.OPEN) {
                    onEventSend(Event.CameraOpened)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onEventSend(Event.CameraFailed(e))
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { previewView }
    )
}

@Composable
private fun InformativeText(text: String) {
    WrapCard {
        Row(
            modifier = Modifier.padding(all = SPACING_SMALL.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WrapIcon(AppIcons.Error)
            Text(
                modifier = Modifier.padding(all = SPACING_SMALL.dp),
                text = text,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@ThemeModePreviews
@Composable
private fun InformativeTextPreview() {
    PreviewTheme {
        InformativeText(
            text = stringResource(R.string.qr_scan_informative_text_presentation_flow)
        )
    }
}