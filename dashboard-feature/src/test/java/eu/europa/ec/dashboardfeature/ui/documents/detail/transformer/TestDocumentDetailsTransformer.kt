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

package eu.europa.ec.dashboardfeature.ui.documents.detail.transformer

import eu.europa.ec.dashboardfeature.ui.documents.detail.transformer.DocumentDetailsTransformer.transformToDocumentDetailsDomain
import eu.europa.ec.dashboardfeature.ui.documents.detail.transformer.DocumentDetailsTransformer.transformToDocumentDetailsUi
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.format.MsoMdocData
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedMdlWithDrivingPrivileges
import eu.europa.ec.testfeature.util.mockedMdocClaim
import eu.europa.ec.testfeature.util.mockedMdocMdlNameSpace
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.extension.toggleExpansionState
import eu.europa.ec.uilogic.extension.withExpansionStateFrom
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever
import java.util.Locale

class TestDocumentDetailsTransformer {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region transformToDocumentDetailsUi

    /**
     * Case 1:
     * 1. An mDL has a plain field and two groups whose Greek titles reverse their order.
     * 2. The user opens the first driving privilege and its second restriction.
     *
     * Case 1 Expected Result:
     * The groups follow the new titles. Only the previously expanded groups stay open,
     * with matching arrows, and the plain field remains visible.
     */
    @Test
    fun `Given expanded driving privileges, When the language changes, Then groups reorder and keep their expansion`() =
        coroutineRule.runTest {
            // Given
            val mdl = mockedMdlWithFamilyNameAndDrivingPrivileges()
            val english = transformClaims(mdl, mockedDefaultLocale)
            val groups = english.filterIsInstance<ExpandableListItemUi.NestedListItem>()
            val privileges = groups.last()
            val firstEntry = privileges.nestedItems.first() as ExpandableListItemUi.NestedListItem
            val codes = firstEntry.nestedItems.filterIsInstance<ExpandableListItemUi.NestedListItem>()
            val expanded = english.toggleExpansionState(privileges.header.itemId)
                .toggleExpansionState(firstEntry.header.itemId)
                .toggleExpansionState(codes.last().header.itemId)

            // When
            val greek = transformClaims(mdl, Locale.forLanguageTag("el-GR"))
                .withExpansionStateFrom(currentItems = expanded)

            // Then
            val translated = greek.filterIsInstance<ExpandableListItemUi.NestedListItem>()
            assertEquals(
                listOf(
                    ListItemMainContentDataUi.Text("Address"),
                    ListItemMainContentDataUi.Text("Driving privileges"),
                ),
                groups.map { group -> group.header.mainContentData },
            )
            assertEquals(
                listOf(
                    ListItemMainContentDataUi.Text("Κατηγορίες"),
                    ListItemMainContentDataUi.Text("Τόπος κατοικίας"),
                ),
                translated.map { group -> group.header.mainContentData },
            )
            assertEquals(privileges.header.itemId, translated.first().header.itemId)
            assertTrue(translated.first().isExpanded)
            assertFalse(translated.last().isExpanded)
            val entries = translated.first().nestedItems
                .filterIsInstance<ExpandableListItemUi.NestedListItem>()
            assertEquals(listOf(true, false), entries.map { entry -> entry.isExpanded })
            val restrictions = entries.first().nestedItems
                .filterIsInstance<ExpandableListItemUi.NestedListItem>()
            assertEquals(codes.last().header.itemId, restrictions.last().header.itemId)
            assertEquals(listOf(false, true), restrictions.map { restriction -> restriction.isExpanded })
            assertEquals(
                ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowUp),
                restrictions.last().header.trailingContentData,
            )
            assertEquals(
                ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowDown),
                restrictions.first().header.trailingContentData,
            )
            assertEquals(
                english.filterIsInstance<ExpandableListItemUi.SingleListItem>().single(),
                greek.filterIsInstance<ExpandableListItemUi.SingleListItem>().single(),
            )
        }

    //endregion

    //region helper functions

    private suspend fun mockedMdlWithFamilyNameAndDrivingPrivileges(): IssuedDocument {
        val mdl = mockedMdlWithDrivingPrivileges()
        val data = mdl.data as MsoMdocData
        val familyName = mockedMdocClaim(
            dataElementName = "family_name",
            nameSpace = mockedMdocMdlNameSpace,
            value = "Smith",
        )
        val claims = data.claims + familyName
        whenever(data.claims).thenReturn(claims)
        return mdl
    }

    private suspend fun transformClaims(
        document: IssuedDocument,
        locale: Locale,
    ): List<ExpandableListItemUi> {
        whenever(resourceProvider.getLocale()).thenReturn(locale)
        return transformToDocumentDetailsDomain(document, resourceProvider).getOrThrow()
            .transformToDocumentDetailsUi(
                userImageClaimKeys = mockedUserImageClaimKeys,
                locale = locale,
            ).documentClaims
    }

    //endregion
}