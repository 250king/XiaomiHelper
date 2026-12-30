/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of XiaomiHelper project
 * Copyright (C) 2026 HowieHChen, howie.dev@outlook.com
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package dev.lackluster.mihelper.hook.rules.shared

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Resolves a web URL to the best local target:
 * 1. Any non-browser app that declares an http/https intent filter matching the URL.
 * 2. Otherwise the system default browser (when it is not a Xiaomi browser).
 */
object LinkTargetResolver {
    private val xiaomiBrowserPackages = setOf(
        "com.android.browser",
        "com.miui.browser",
        "com.mi.globalbrowser",
        "com.xiaomi.browser",
    )

    fun isXiaomiBrowser(pkg: String?): Boolean = pkg in xiaomiBrowserPackages

    fun resolveNativeApp(context: Context, uri: Uri?): String? {
        if (uri == null) return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val pm = context.packageManager
        val browserPackages = genericBrowserPackages(context, pm)
        val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val handlers = runCatching {
            pm.queryIntentActivities(viewIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull().orEmpty()
        return handlers.asSequence()
            .mapNotNull { it.activityInfo }
            .firstOrNull { info ->
                val pkg = info.packageName
                pkg != "android" &&
                    pkg != "com.android.intentresolver" &&
                    !info.name.endsWith(".ResolverActivity") &&
                    !isXiaomiBrowser(pkg) &&
                    pkg !in browserPackages
            }
            ?.packageName
    }

    fun resolveDefaultBrowser(context: Context): String? {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        return runCatching {
            context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.takeIf {
                    it.packageName != "android" &&
                        it.packageName != "com.android.intentresolver" &&
                        !it.name.endsWith(".ResolverActivity")
                }
                ?.packageName
                ?.takeIf { !isXiaomiBrowser(it) }
        }.getOrNull()
    }

    fun resolvePreferredPackage(context: Context, uri: Uri?): String? =
        resolveNativeApp(context, uri) ?: resolveDefaultBrowser(context)

    private fun genericBrowserPackages(context: Context, pm: PackageManager): Set<String> {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        val result = mutableSetOf<String>()
        runCatching {
            pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { it.activityInfo?.packageName }
                .filter {
                    it != "android" &&
                        it != "com.android.intentresolver" &&
                        !it.endsWith(".ResolverActivity")
                }
                .forEach(result::add)
        }
        return result
    }

    fun findWebUriInJson(root: JSONObject?): Uri? {
        if (root == null) return null
        val visited = HashSet<Any>()
        return findWebUriInJsonValue(root, 0, visited)
    }

    private fun findWebUriInJsonValue(
        value: Any?,
        depth: Int,
        visited: MutableSet<Any>,
    ): Uri? {
        if (value == null || depth > 6) return null
        return when (value) {
            is String -> findWebUriInText(value)
            is JSONObject -> {
                if (!visited.add(value)) return null
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = value.opt(key)
                    if (key.contains("text", true) || key.contains("url", true) ||
                        key.contains("intent", true) || key.contains("link", true) ||
                        item is JSONObject || item is JSONArray
                    ) {
                        findWebUriInJsonValue(item, depth + 1, visited)?.let { return it }
                    }
                }
                null
            }
            is JSONArray -> {
                for (index in 0 until minOf(value.length(), 64)) {
                    findWebUriInJsonValue(value.opt(index), depth + 1, visited)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    fun findWebUriInText(raw: String?): Uri? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val decoded = runCatching { Uri.decode(value) }.getOrDefault(value)
        val normalized = decoded
            .replace("\\u003d", "=")
            .replace("\\u0026", "&")
            .replace("\\/", "/")
        directWebUri(normalized)?.let { return it }
            ?: Regex("""(?i)https?://[^\s\"'<>\\]+""")
                .find(normalized)
                ?.value
                ?.trimEnd(')', ']', '}', ',', '.', ';')
                ?.let { candidate ->
                    runCatching { Uri.parse(candidate) }.getOrNull()
                }
                ?.let { return it }
        val intentMatch = Regex("""(?i)intent:[^\s\"'<>]+""").find(normalized)
            ?: return null
        val intent = runCatching {
            Intent.parseUri(intentMatch.value, Intent.URI_INTENT_SCHEME)
        }.getOrNull() ?: return null
        return extractWebUriFromIntent(intent, 0)
    }

    private fun directWebUri(value: String): Uri? {
        if (!value.startsWith("http://", true) && !value.startsWith("https://", true)) {
            return null
        }
        val candidate = value.trimEnd(')', ']', '}', ',', '.', ';')
        return runCatching { Uri.parse(candidate) }
            .getOrNull()
            ?.takeIf { !it.host.isNullOrBlank() && it.toString().none(Char::isWhitespace) }
    }

    private fun extractWebUriFromIntent(intent: Intent, depth: Int): Uri? {
        if (depth > 4) return null
        val data = intent.data
        if (data != null) {
            when (data.scheme?.lowercase()) {
                "http", "https" -> if (!data.host.isNullOrBlank()) return data
                "intent" -> {
                    val nested = runCatching {
                        Intent.parseUri(data.toString(), Intent.URI_INTENT_SCHEME)
                    }.getOrNull()
                    if (nested != null) {
                        extractWebUriFromIntent(nested, depth + 1)?.let { return it }
                    }
                }
                else -> {
                    val nested = runCatching {
                        Intent.parseUri(data.toString(), Intent.URI_INTENT_SCHEME)
                    }.getOrNull()
                    if (nested != null && nested !== intent) {
                        extractWebUriFromIntent(nested, depth + 1)?.let { return it }
                    }
                }
            }
        }
        intent.extras?.let { extras ->
            for (key in extras.keySet()) {
                when (val value = runCatching { extras.get(key) }.getOrNull()) {
                    is String -> findWebUriInText(value)?.let { return it }
                    is Uri -> {
                        val scheme = value.scheme?.lowercase()
                        if ((scheme == "http" || scheme == "https") && !value.host.isNullOrBlank()) {
                            return value
                        }
                    }
                    is Intent -> extractWebUriFromIntent(value, depth + 1)?.let { return it }
                }
            }
        }
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                val item = clip.getItemAt(index)
                val text = item.text?.toString() ?: item.uri?.toString()
                findWebUriInText(text)?.let { return it }
            }
        }
        return null
    }

    private val currentApplicationMethod by lazy {
        runCatching {
            Class.forName("android.app.ActivityThread")
                .getDeclaredMethod("currentApplication")
                .apply { isAccessible = true }
        }.getOrNull()
    }

    fun currentApplication(): Context? = runCatching {
        currentApplicationMethod?.invoke(null) as? Context
    }.getOrNull()
}
