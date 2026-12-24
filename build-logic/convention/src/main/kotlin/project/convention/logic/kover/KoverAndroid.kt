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

package project.convention.logic.kover

import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

private const val COMPOSABLE = "androidx.compose.runtime.Composable"

/**
 * Leaves what unit tests do not aim at out of the coverage report: generated code, dependency
 * injection, navigation graphs and shared components ([excludedClasses], [excludedPackages]), and
 * every Composable. The few tests that these have do not count in the report.
 */
fun Project.excludeFromKoverReport(
    excludedClasses: List<String>,
    excludedPackages: List<String>,
) {
    configure<KoverProjectExtension> {
        reports {
            filters {
                excludes {
                    classes(excludedClasses)
                    packages(excludedPackages)
                    annotatedBy(COMPOSABLE)
                }
            }
        }
    }
}