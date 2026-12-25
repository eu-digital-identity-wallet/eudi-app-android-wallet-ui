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

package eu.europa.ec.corelogic.model

import eu.europa.ec.eudi.wallet.document.DocumentId

/**
 * A revocation or suspension recorded for a document, which must not be presented meanwhile.
 *
 * @property documentId The id of the document.
 * @property isSuspended Whether its issuer suspended it, which can be lifted, unlike a revocation.
 */
data class RevokedDocumentDomain(
    val documentId: DocumentId,
    val isSuspended: Boolean,
)
