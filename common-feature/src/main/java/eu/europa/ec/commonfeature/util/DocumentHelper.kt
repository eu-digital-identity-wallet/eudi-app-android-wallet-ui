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

package eu.europa.ec.commonfeature.util

import eu.europa.ec.businesslogic.extension.decodeFromBase64ToString
import eu.europa.ec.businesslogic.extension.encodeToBase64String
import eu.europa.ec.businesslogic.util.safeLet
import eu.europa.ec.businesslogic.util.toDateFormatted
import eu.europa.ec.corelogic.extension.identifierString
import eu.europa.ec.corelogic.extension.removeEmptyGroups
import eu.europa.ec.corelogic.extension.sortRecursivelyBy
import eu.europa.ec.corelogic.extension.toClaimPathSegment
import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimPathSegment
import eu.europa.ec.corelogic.model.ClaimType
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.format.DocumentClaim
import eu.europa.ec.eudi.wallet.document.format.MsoMdocClaim
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcClaim
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

fun extractValueFromDocumentOrEmpty(
    document: IssuedDocument,
    key: String,
): String {
    return document.data.claims
        .firstOrNull { it.identifierString == key }
        ?.value
        ?.toString()
        ?: ""
}

/** True if [key] names a claim that holds a picture of the holder, per [userImageClaimKeys]. */
fun keyIsUserImage(key: String, userImageClaimKeys: Set<String>): Boolean {
    return key in userImageClaimKeys
}

fun keyIsSignature(key: String): Boolean {
    return key == DocumentJsonKeys.SIGNATURE
}

private fun keyIsUserPseudonym(key: String): Boolean {
    return key == DocumentJsonKeys.USER_PSEUDONYM
}

private fun keyIsGender(key: String): Boolean {
    val listOfGenderKeys = DocumentJsonKeys.GENDER_KEYS
    return listOfGenderKeys.contains(key)
}

private fun getGenderValue(value: String, resourceProvider: ResourceProvider): String =
    when (value) {
        "0" -> {
            resourceProvider.getString(R.string.request_gender_not_known)
        }

        "1" -> {
            resourceProvider.getString(R.string.request_gender_male)
        }

        "2" -> {
            resourceProvider.getString(R.string.request_gender_female)
        }

        "9" -> {
            resourceProvider.getString(R.string.request_gender_not_applicable)
        }

        else -> {
            value
        }
    }

fun getReadableNameFromIdentifier(
    claimMetaData: IssuerMetadata.Claim?,
    userLocale: Locale,
    fallback: String,
): String = claimMetaData
    .localizedLabel(fallback = fallback)
    .resolve(userLocale)

private fun IssuerMetadata.Claim?.localizedLabel(
    fallback: String,
    suffix: String = "",
): LocalizedLabel =
    LocalizedLabel(
        fallback = fallback + suffix,
        translations = this?.display.orEmpty().map { display ->
            LocalizedLabel.Translation(
                locale = display.locale,
                text = display.name?.plus(suffix),
            )
        }
    )

/**
 * [groupPath] follows the keys and array indices of the source value as we descend.
 * All leaves of that value keep the same [disclosurePath].
 */
fun createKeyValue(
    item: Any,
    groupKey: String,
    childKey: String = "",
    disclosurePath: ClaimPathDomain,
    groupPath: ClaimPathDomain,
    resourceProvider: ResourceProvider,
    claimMetaData: IssuerMetadata.Claim?,
    allItems: MutableList<ClaimDomain>,
) {

    fun addFlatOrGroupedChildren(
        allItems: MutableList<ClaimDomain>,
        children: List<ClaimDomain>,
        groupKey: String,
        predicate: () -> Boolean
    ) {

        val groupIsAlreadyPresent = children
            .filterIsInstance<ClaimDomain.Group>()
            .any { it.key == groupKey }

        if (predicate() && !groupIsAlreadyPresent) {
            allItems.add(
                ClaimDomain.Group(
                    key = groupKey,
                    title = claimMetaData.localizedLabel(fallback = groupKey),
                    path = groupPath,
                    items = children
                )
            )
        } else {
            allItems.addAll(children)
        }
    }

    when (item) {

        is Map<*, *> -> {

            val children: MutableList<ClaimDomain> = mutableListOf()
            val childKeys: MutableList<String> = mutableListOf()

            item.forEach { (key, value) ->
                safeLet(key as? String, value) { key, value ->

                    val newGroupKey = if (value is Collection<*>) key else groupKey
                    val newChildKey = if (value is Collection<*>) "" else key

                    childKeys.add(newChildKey)

                    createKeyValue(
                        item = value,
                        groupKey = newGroupKey,
                        childKey = newChildKey,
                        disclosurePath = disclosurePath,
                        groupPath = groupPath.child(ClaimPathSegment.Key(key)),
                        resourceProvider = resourceProvider,
                        claimMetaData = null,
                        allItems = children
                    )
                }
            }

            addFlatOrGroupedChildren(
                allItems = allItems,
                children = children,
                groupKey = groupKey,
            ) {
                childKeys.none { it.isEmpty() }
            }
        }

        is Collection<*> -> {

            val groupedChildren: MutableList<ClaimDomain> = mutableListOf()
            val isMultiElement = item.size > 1
            val isRecordLevel = childKey.isEmpty()

            item.forEachIndexed { index, value ->
                value?.let { entry ->

                    val entryChildren: MutableList<ClaimDomain> = mutableListOf()
                    val entryPath = groupPath.child(ClaimPathSegment.Index(index))

                    createKeyValue(
                        item = entry,
                        groupKey = groupKey,
                        disclosurePath = disclosurePath,
                        groupPath = entryPath,
                        resourceProvider = resourceProvider,
                        claimMetaData = claimMetaData,
                        allItems = entryChildren
                    )

                    val shouldCreateSubGroup = isMultiElement
                            && isRecordLevel
                            && entryChildren.size > 1
                            && entryChildren.none { child ->
                        child is ClaimDomain.Group && child.key == groupKey
                    }

                    if (shouldCreateSubGroup) {

                        val position = index + 1

                        groupedChildren.add(
                            ClaimDomain.Group(
                                key = "$groupKey-$position",
                                title = claimMetaData.localizedLabel(
                                    fallback = groupKey,
                                    suffix = " $position"
                                ),
                                path = entryPath,
                                items = entryChildren
                            )
                        )
                    } else {
                        groupedChildren.addAll(entryChildren)
                    }
                }
            }

            addFlatOrGroupedChildren(
                allItems = allItems,
                children = groupedChildren,
                groupKey = groupKey,
            ) {
                childKey.isEmpty()
            }
        }

        else -> {

            val base64Image = (item as? ByteArray)?.encodeToBase64String()

            val date: String? = (item as? String)?.toDateFormatted()
                ?: (item as? LocalDate)?.toDateFormatted()

            val formattedValue = when {
                base64Image != null -> base64Image
                keyIsGender(groupKey) -> getGenderValue(item.toString(), resourceProvider)
                keyIsUserPseudonym(groupKey) -> item.toString().decodeFromBase64ToString()
                date != null -> date
                item is Boolean -> resourceProvider.getString(
                    resId = if (item)
                        R.string.document_details_boolean_item_true_readable_value
                    else
                        R.string.document_details_boolean_item_false_readable_value
                )

                else -> item.toString()
            }

            val title = if (childKey.isEmpty()) {
                claimMetaData.localizedLabel(fallback = groupKey)
            } else {
                LocalizedLabel(childKey)
            }
            allItems.add(
                ClaimDomain.Primitive(
                    key = childKey.ifEmpty { groupKey },
                    title = title,
                    path = disclosurePath,
                    isRequired = false,
                    value = formattedValue
                )
            )
        }
    }
}

fun documentHasExpired(
    documentExpirationDate: Instant,
    currentDate: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): Boolean {
    return runCatching {
        // Convert Instant to LocalDate using the provided ZoneId
        val localDateOfDocumentExpiration = documentExpirationDate
            .atZone(zoneId)
            .toLocalDate()

        // Check if the current date is after the document expiration date
        currentDate.isAfter(localDateOfDocumentExpiration)
    }.getOrElse {
        // Default to false in case of any exception
        false
    }
}

private fun insertPath(
    tree: List<ClaimDomain>,
    path: ClaimPathDomain,
    disclosurePath: ClaimPathDomain,
    claims: List<DocumentClaim>,
    resourceProvider: ResourceProvider,
): List<ClaimDomain> {
    if (path.segments.isEmpty()) return tree

    val key = path.segments.first()
    // segment as a string, for the String-keyed node/claim lookups below
    val keyString: String = key.toString()

    val existingNode = tree.find {
        when (val type = disclosurePath.type) {
            is ClaimType.MsoMdoc -> {
                it.key == keyString && it.nameSpace == type.namespace
            }

            is ClaimType.SdJwtVc -> {
                it.key == keyString
            }
        }
    }

    val currentClaim: DocumentClaim? =
        when (val type = disclosurePath.type) {
            is ClaimType.MsoMdoc -> {
                claims
                    .filterIsInstance<MsoMdocClaim>()
                    .find { it.dataElementName == keyString && it.nameSpace == type.namespace }
            }

            is ClaimType.SdJwtVc -> {
                claims.filterIsInstance<SdJwtVcClaim>()
                    .find { it.pathElement.toClaimPathSegment() == key }
            }
        }

    return if (path.segments.size == 1) {
        // Leaf node (Primitive or Nested Structure)
        if (existingNode == null && currentClaim != null) {
            currentClaim.value?.let { safeClaimValue ->
                val accumulatedClaims: MutableList<ClaimDomain> = mutableListOf()

                createKeyValue(
                    item = safeClaimValue,
                    groupKey = currentClaim.identifierString,
                    disclosurePath = disclosurePath,
                    groupPath = disclosurePath,
                    resourceProvider = resourceProvider,
                    claimMetaData = currentClaim.issuerMetadata,
                    allItems = accumulatedClaims,
                )

                tree + accumulatedClaims
            } ?: tree // No value to add (claim value is null), return unchanged
        } else {
            tree // Already exists or not available, return unchanged
        }
    } else {
        // Group node (Intermediate)
        val childClaims = (currentClaim as? SdJwtVcClaim)?.children ?: claims
        val updatedNode = if (existingNode is ClaimDomain.Group) {
            // Update existing group by inserting the next path segment into its items
            existingNode.copy(
                items = insertPath(
                    tree = existingNode.items,
                    path = path.copy(segments = path.segments.drop(1)),
                    disclosurePath = disclosurePath,
                    claims = childClaims,
                    resourceProvider = resourceProvider,
                )
            )
        } else {
            // Create a new group and insert the next path segment
            val groupKey = currentClaim?.identifierString ?: keyString
            ClaimDomain.Group(
                key = groupKey,
                title = currentClaim?.issuerMetadata.localizedLabel(fallback = groupKey),
                path = ClaimPathDomain(
                    segments = disclosurePath.segments.take((disclosurePath.segments.size - path.segments.size) + 1),
                    type = path.type
                ),
                items = insertPath(
                    tree = emptyList(),
                    path = path.copy(segments = path.segments.drop(1)),
                    disclosurePath = disclosurePath,
                    claims = childClaims,
                    resourceProvider = resourceProvider,
                )
            )
        }

        // Replace or add the updated node
        tree.filter {
            when (val type = disclosurePath.type) {
                is ClaimType.MsoMdoc -> {
                    it.key != keyString || it.nameSpace != type.namespace
                }

                is ClaimType.SdJwtVc -> {
                    it.key != keyString
                }
            }
        } + updatedNode
    }
}

// Function to build the tree from a list of paths
fun transformPathsToDomainClaims(
    paths: List<ClaimPathDomain>,
    claims: List<DocumentClaim>,
    resourceProvider: ResourceProvider,
): List<ClaimDomain> {
    val locale = resourceProvider.getLocale()
    return paths.fold<ClaimPathDomain, List<ClaimDomain>>(initial = emptyList()) { acc, path ->
        insertPath(
            tree = acc,
            path = path,
            disclosurePath = path,
            claims = claims,
            resourceProvider = resourceProvider,
        )
    }.removeEmptyGroups()
        .sortRecursivelyBy { claim ->
            claim.title.resolve(locale).lowercase()
        }
}