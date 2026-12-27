package org.yazhi.saigai.ui

import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Runs [content] with resources resolving in [code]'s locale, so `stringResource`
 * follows the app's selected language pack rather than the phone's system locale.
 *
 * M5 promises a pack changes screen text, phrasing and audio together; without this,
 * picking Hindi translated the cards but left every button in English, because
 * Android resolves resources by system locale.
 *
 * All locales are bundled in the APK, so this deliberately does not use Play Core's
 * per-app language API — hence the lint suppression rather than a dependency.
 *
 * The Context handed down is NOT an Activity, so [LocalActivityResultRegistryOwner]
 * has to be re-provided explicitly — otherwise `rememberLauncherForActivityResult`
 * throws "No ActivityResultRegistryOwner was provided" and the camera/mic permission
 * dialogs crash the screen. That regression is covered by running the app, not by
 * the unit tests.
 */
@SuppressLint("AppBundleLocaleChanges")
@Composable
fun LocalizedContent(
    code: String,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val registryOwner = LocalActivityResultRegistryOwner.current

    val localized = remember(code, context, configuration) {
        val localizedConfiguration = Configuration(configuration)
        localizedConfiguration.setLocale(Locale.forLanguageTag(code))
        context.createConfigurationContext(localizedConfiguration)
    }

    // Pin the provided Configuration to the localized context. Reading
    // `resources.configuration` inline hands a fresh instance to every recomposition,
    // which makes descendants invalidate continuously on a slow device.
    val localizedConfiguration = remember(localized) { localized.resources.configuration }

    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localizedConfiguration,
    ) {
        // Re-provide the owner when one exists: the localized Context is not an
        // Activity, so the default lookup would no longer find it.
        if (registryOwner == null) {
            content()
        } else {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                content()
            }
        }
    }
}
