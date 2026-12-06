plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt.plugin) apply false
    alias(libs.plugins.room) apply false
}

// Guard 1: Verify every resolved androidx.ink:* artifact in :app is strictly 1.0.0
tasks.register("verifyInkVersions") {
    group = "verification"
    description = "Fails if any resolved androidx.ink:* dependency in :app is not 1.0.0"
    doLast {
        val appProject = project(":app")
        val targetConfigs = listOf("debugRuntimeClasspath", "releaseRuntimeClasspath")
        val violations = mutableListOf<String>()
        var verifiedCount = 0
        for (configName in targetConfigs) {
            val cfg = appProject.configurations.findByName(configName) ?: continue
            cfg.incoming.resolutionResult.allComponents.forEach { component ->
                val mv = component.moduleVersion ?: return@forEach
                if (mv.group == "androidx.ink") {
                    verifiedCount++
                    if (mv.version != "1.0.0") {
                        violations += "$configName -> ${mv.group}:${mv.name}:${mv.version}"
                    }
                }
            }
        }
        if (verifiedCount == 0) {
            throw GradleException("verifyInkVersions FAILED: no androidx.ink:* dependencies found on :app classpath")
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Ink version policy violation (must be 1.0.0):\n" + violations.joinToString("\n"))
        }
        logger.lifecycle("verifyInkVersions PASSED: all $verifiedCount resolved androidx.ink:* entries in :app are strictly 1.0.0")
    }
}

// Guard 2: Verify zero telemetry / analytics / crash-reporting SDKs on runtime classpath
tasks.register("verifyNoTelemetry") {
    group = "verification"
    description = "Fails if any telemetry/analytics SDK appears on :app runtime classpath"
    doLast {
        val forbidden = listOf(
            "com.google.firebase",
            "com.google.android.gms:play-services-analytics",
            "io.sentry",
            "com.crashlytics",
            "com.amplitude",
            "com.mixpanel",
        )
        // Non-telemetry DI/JSON utility artifacts transitively required by ML Kit Digital Ink
        val allowedMlKitUtilities = setOf(
            "com.google.firebase:firebase-encoders",
            "com.google.firebase:firebase-encoders-json",
            "com.google.firebase:firebase-components",
            "com.google.firebase:firebase-annotations",
        )
        val appProject = project(":app")
        val violations = mutableListOf<String>()
        for (configName in listOf("debugRuntimeClasspath", "releaseRuntimeClasspath")) {
            val cfg = appProject.configurations.findByName(configName) ?: continue
            cfg.incoming.resolutionResult.allComponents.forEach { component ->
                val mv = component.moduleVersion ?: return@forEach
                val coord = "${mv.group}:${mv.name}"
                if (coord !in allowedMlKitUtilities &&
                    forbidden.any { coord.startsWith(it) || mv.group.startsWith(it) }
                ) {
                    violations += "$configName -> $coord:${mv.version}"
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Privacy policy violation (forbidden telemetry SDKs):\n" + violations.joinToString("\n"))
        }
        logger.lifecycle("verifyNoTelemetry PASSED: zero telemetry SDKs found")
    }
}

// Guard 3: Verify kapt is never applied anywhere in the project
tasks.register("verifyNoKapt") {
    group = "verification"
    description = "Fails if kotlin-kapt is applied in any subproject"
    doLast {
        val violations = subprojects.filter {
            it.plugins.hasPlugin("org.jetbrains.kotlin.kapt") || it.plugins.hasPlugin("kotlin-kapt")
        }.map { it.path }
        if (violations.isNotEmpty()) {
            throw GradleException("kapt is forbidden (use KSP): $violations")
        }
        logger.lifecycle("verifyNoKapt PASSED")
    }
}
