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

package eu.europa.ec.storagelogic.dao

import androidx.room.Room
import eu.europa.ec.storagelogic.model.TransactionLog
import eu.europa.ec.storagelogic.service.DatabaseService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TestTransactionLogDao {

    private val database = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(),
        DatabaseService::class.java,
    ).allowMainThreadQueries().build()

    private val dao = database.transactionLogDao()

    @After
    fun after() {
        database.close()
    }

    /**
     * 1. A presentation is stored and its registration check is recorded.
     * 2. Wallet Core writes the same presentation again, without the check.
     *
     * Expected result:
     * The new content is stored and the check is kept.
     */
    @Test
    fun `Given a presentation with a recorded check, When it is written again, Then the check stays`() =
        runBlocking {
            // Given
            dao.store(mockedPresentation)
            recordCheck(check = "NOT_VERIFIED", failureReason = "EXPIRED")

            // When
            dao.store(mockedPresentation.copy(value = "completed"))

            // Then
            assertEquals(
                mockedPresentation.copy(
                    value = "completed",
                    registrationCheck = "NOT_VERIFIED",
                    registrationFailureReason = "EXPIRED",
                ),
                dao.retrieve(mockedPresentation.identifier),
            )
        }

    @Test
    fun `Given a presentation with a recorded check, When it is updated, Then the check stays`() =
        runBlocking {
            // Given
            dao.store(mockedPresentation)
            recordCheck(check = "VERIFIED", failureReason = null)

            // When
            dao.update(mockedPresentation.copy(value = "completed"))

            // Then
            assertEquals(
                mockedPresentation.copy(value = "completed", registrationCheck = "VERIFIED"),
                dao.retrieve(mockedPresentation.identifier),
            )
        }

    @Test
    fun `Given a recorded check, When another one follows, Then the first one stays`() =
        runBlocking {
            // Given
            dao.store(mockedPresentation)
            recordCheck(check = "NOT_VERIFIED", failureReason = "EXPIRED")

            // When
            recordCheck(check = "VERIFIED", failureReason = null)

            // Then
            assertEquals(
                mockedPresentation.copy(
                    registrationCheck = "NOT_VERIFIED",
                    registrationFailureReason = "EXPIRED",
                ),
                dao.retrieve(mockedPresentation.identifier),
            )
        }

    @Test
    fun `Given a check for one presentation, When it is recorded, Then the others have none`() =
        runBlocking {
            // Given
            dao.storeAll(listOf(mockedPresentation, mockedOtherPresentation))

            // When
            recordCheck(check = "VERIFIED", failureReason = null)

            // Then
            assertEquals(mockedOtherPresentation, dao.retrieve(mockedOtherPresentation.identifier))
        }

    /**
     * 1. An action is stored with its presentation and the way it was sent.
     * 2. It is written again with another presentation and another way.
     *
     * Expected result:
     * The first presentation and the first way are kept.
     */
    @Test
    fun `Given a stored action, When it is written again, Then its presentation and method stay`() =
        runBlocking {
            // Given
            dao.storeAll(listOf(mockedPresentation, mockedOtherPresentation, mockedAction))

            // When
            dao.store(
                mockedAction.copy(
                    value = "completed",
                    parentPresentationId = mockedOtherPresentation.identifier,
                    communicationMethod = "phone",
                )
            )

            // Then
            assertEquals(
                mockedAction.copy(value = "completed"),
                dao.retrieve(mockedAction.identifier),
            )
        }

    @Test
    fun `Given a presentation with an action, When the presentation is written again, Then the action stays`() =
        runBlocking {
            // Given
            dao.storeAll(listOf(mockedPresentation, mockedAction))

            // When
            dao.store(mockedPresentation.copy(value = "completed"))

            // Then
            assertEquals(mockedAction, dao.retrieve(mockedAction.identifier))
        }

    @Test
    fun `Given two presentations with actions, When one is observed, Then only its actions are returned`() =
        runBlocking {
            // Given
            dao.storeAll(
                listOf(
                    mockedPresentation,
                    mockedOtherPresentation,
                    mockedAction,
                    mockedAction.copy(
                        identifier = "other-action",
                        parentPresentationId = mockedOtherPresentation.identifier,
                    ),
                )
            )

            // When
            val actions = dao.observeByParentPresentationId(mockedPresentation.identifier).first()

            // Then
            assertEquals(listOf(mockedAction), actions)
        }

    @Test
    fun `Given a presentation with an action, When the presentation is deleted, Then only both of them go`() =
        runBlocking {
            // Given
            dao.storeAll(listOf(mockedPresentation, mockedOtherPresentation, mockedAction))

            // When
            dao.delete(mockedPresentation.identifier)

            // Then
            assertEquals(listOf(mockedOtherPresentation), dao.retrieveAll())
        }

    @Test
    fun `Given a presentation with an action, When the action is deleted, Then the presentation stays`() =
        runBlocking {
            // Given
            dao.storeAll(listOf(mockedPresentation, mockedAction))

            // When
            dao.delete(mockedAction.identifier)

            // Then
            assertNull(dao.retrieve(mockedAction.identifier))
            assertEquals(listOf(mockedPresentation), dao.retrieveAll())
        }

    @Test
    fun `Given stored entries, When all are deleted, Then the history is empty`() =
        runBlocking {
            // Given
            dao.storeAll(listOf(mockedPresentation, mockedOtherPresentation, mockedAction))

            // When
            dao.deleteAll()

            // Then
            assertTrue(dao.retrieveAll().isEmpty())
        }

    private suspend fun recordCheck(check: String, failureReason: String?) {
        dao.recordRegistrationCheck(
            identifier = mockedPresentation.identifier,
            check = check,
            failureReason = failureReason,
        )
    }

    private val mockedPresentation = TransactionLog(
        identifier = "presentation",
        value = "started",
        parentPresentationId = null,
        communicationMethod = null,
    )

    private val mockedOtherPresentation = mockedPresentation.copy(identifier = "other")

    private val mockedAction = TransactionLog(
        identifier = "action",
        value = "requested",
        parentPresentationId = mockedPresentation.identifier,
        communicationMethod = "email",
    )
}
