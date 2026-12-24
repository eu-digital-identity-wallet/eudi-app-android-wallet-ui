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

package eu.europa.ec.dashboardfeature.interactor

import android.app.Activity
import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.dashboardfeature.ui.document_sign.model.DocumentSignButtonUi
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.isA
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestDocumentSignInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var logController: LogController

    @Mock
    private lateinit var activity: Activity

    @Mock
    private lateinit var contentResolver: ContentResolver

    @Mock
    private lateinit var uri: Uri

    private lateinit var interactor: DocumentSignInteractor

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        interactor = DocumentSignInteractorImpl(
            resourceProvider = resourceProvider,
            logController = logController,
        )

        whenever(activity.contentResolver).thenReturn(contentResolver)
        whenever(resourceProvider.getString(R.string.document_sign_open_failed))
            .thenReturn(mockedOpenFailedText)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getItemUi
    @Test
    fun `Given the select-document text, When getItemUi is called, Then the expected DocumentSignButtonUi is returned`() {
        // Given
        whenever(resourceProvider.getString(R.string.document_sign_select_document))
            .thenReturn(mockedSelectDocumentText)

        // When
        val result = interactor.getItemUi()

        // Then
        val expectedResult = DocumentSignButtonUi(
            data = ListItemDataUi(
                itemId = "documentSignButtonId",
                mainContentData = ListItemMainContentDataUi.Text(text = mockedSelectDocumentText),
                trailingContentData = ListItemTrailingContentDataUi.Icon(iconData = AppIcons.Add),
            )
        )
        assertEquals(expectedResult, result)
    }
    //endregion

    //region launchRqesSdk
    @Test
    fun `Given a document with a file name, When launchRqesSdk is called, Then the signing SDK opens`() {
        // Given
        val cursor: Cursor = mock()
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(0)).thenReturn("contract.pdf")
        whenever(contentResolver.query(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(cursor)
        whenever(activity.cacheDir).thenReturn(temporaryFolder.root)

        // When
        val result = interactor.launchRqesSdk(context = activity, uri = uri)

        // Then
        assertEquals(DocumentSignInteractorLaunchPartialState.Success, result)
        verify(activity).startActivity(any())
    }

    /** Some apps offer a document without telling its name, which the signing SDK needs. */
    @Test
    fun `Given a document without a file name, When launchRqesSdk is called, Then a failure is returned and the error is logged`() {
        // Given
        val cursor: Cursor = mock()
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(-1)
        whenever(contentResolver.query(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(cursor)

        // When
        val result = interactor.launchRqesSdk(context = activity, uri = uri)

        // Then
        assertEquals(
            DocumentSignInteractorLaunchPartialState.Failure(errorMessage = mockedOpenFailedText),
            result
        )
        verify(logController).e(any(), isA<EudiRQESUiError>())
        verify(activity, never()).startActivity(any())
    }

    @Test
    fun `Given an app that refuses to describe its document, When launchRqesSdk is called, Then a failure is returned`() {
        // Given
        whenever(contentResolver.query(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenThrow(SecurityException("refused"))

        // When
        val result = interactor.launchRqesSdk(context = activity, uri = uri)

        // Then
        assertEquals(
            DocumentSignInteractorLaunchPartialState.Failure(errorMessage = mockedOpenFailedText),
            result
        )
    }
    //endregion

    //region mocked objects
    private val mockedSelectDocumentText = "Select document"
    private val mockedOpenFailedText = "The document could not be opened."
    //endregion
}