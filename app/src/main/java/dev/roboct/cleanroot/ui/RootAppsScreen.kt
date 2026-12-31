// SPDX-License-Identifier: GPL-3.0-or-later
package dev.roboct.cleanroot.am.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import dev.roboct.cleanroot.am.root.RootApp
import dev.roboct.cleanroot.am.root.RootPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Static allowlist of apps that may ask rootd for uid=0.
 *
 * Only package names are stored (root-owned file, managed by `cleanroot
 * policy`).  rootd resolves SO_PEERCRED -> package and allows uid=0 only;
 * changing the switch affects new su requests; already-running root
 * processes are not killed.  Toggling off/on requires a running rootd.
 */
@Composable
fun RootAppsScreen(
    modifier: Modifier = Modifier,
    rooted: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<RootApp>>(emptyList()) }
    var allowed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var onlyUser by remember { mutableStateOf(true) }
    var accessFilter by remember { mutableStateOf(0) } // 0 all, 1 without access, 2 with access
    var busyPackage by remember { mutableStateOf<String?>(null) }
    var bulkBusy by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(rooted, reload) {
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            val installed = runCatching { RootPolicy.loadInstalledApps(context) }
                .getOrElse { emptyList() }
            val allowedSet = if (rooted) {
                runCatching { RootPolicy.loadAllowed() }.getOrDefault(emptySet())
            } else emptySet()
            installed to allowedSet
        }
        apps = result.first
        allowed = result.second
        loading = false
    }

    // The installed-app rows carry the policy snapshot only after withPolicy;
    // using the raw list here kept every Switch off even though `policy allow`
    // had succeeded (the allowed set is used for the counter and the rows).
    val appsWithPolicy = remember(apps, allowed) { RootPolicy.withPolicy(apps, allowed) }
    val filtered = appsWithPolicy.filter { app ->
        (!onlyUser || !app.isSystem) &&
            when (accessFilter) {
                1 -> !app.allowed
                2 -> app.allowed
                else -> true
            } &&
            (query.isBlank() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true))
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = TiraBackground,
        contentColor = TiraText,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Left column: everything except the app list.
            Column(
                modifier = Modifier.weight(0.38f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Root apps",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TiraText,
                        )
                    }
                    TextButton(
                        onClick = { reload++ },
                        enabled = !loading && busyPackage == null && !bulkBusy,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reload")
                    }
                }

                Text(
                    "Allowlist of apps that may request uid 0 from rootd. " +
                        "Only user 0, uid=0 and no context change — trusted callers are unchanged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TiraTextDim,
                )

                if (!rooted) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = TiraCaramel.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = TiraCaramel)
                            Text(
                                "rootd is not running — obtain root first. Toggles are disabled.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TiraCaramel,
                            )
                        }
                    }
                }

                error?.let { message ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text("Search name or package") },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Switch(
                        colors = tiraSwitchColors(),
                        checked = onlyUser,
                        onCheckedChange = { onlyUser = it },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "User apps only",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TiraText,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("All", "No access", "With access").forEachIndexed { index, label ->
                        FilterChip(
                            selected = accessFilter == index,
                            onClick = { accessFilter = index },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                labelColor = TiraTextDim,
                                selectedLabelColor = TiraText,
                                containerColor = TiraCardHigh,
                                selectedContainerColor = TiraCaramel.copy(alpha = 0.25f),
                            ),
                        )
                    }
                }

                Text(
                    "Revoking affects new requests only; an already-running root process is not killed. " +
                        "If several packages share a UID, allowing any one grants that whole UID.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TiraTextDim,
                )

                Spacer(Modifier.weight(1f))

                TextButton(
                    onClick = { confirmRevoke = true },
                    enabled = rooted && allowed.isNotEmpty() && busyPackage == null && !bulkBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Revoke all",
                        color = if (rooted && allowed.isNotEmpty() && busyPackage == null && !bulkBusy)
                            TiraRed else TiraTextDim,
                    )
                }
            }

            // Right column: the app list gets the full height of the screen.
            Column(
                modifier = Modifier.weight(0.62f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Applications",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TiraText,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${allowed.size} allowed / ${filtered.size} shown",
                        style = MaterialTheme.typography.labelSmall,
                        color = TiraTextDim,
                    )
                }

                if (loading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                } else if (filtered.isEmpty()) {
                    Text(
                        "No apps match this filter.",
                        color = TiraTextDim,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            RootAppRow(
                                app = app,
                                enabled = rooted && busyPackage == null && !bulkBusy,
                                busy = busyPackage == app.packageName,
                                onToggle = { allow ->
                                    if (busyPackage != null || bulkBusy) return@RootAppRow
                                    busyPackage = app.packageName
                                    error = null
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            RootPolicy.setAllowed(app.packageName, allow)
                                        }
                                        busyPackage = null
                                        if (ok) {
                                            reload++
                                        } else {
                                            error = "Failed to update policy for ${app.packageName}. " +
                                                "Check that rootd is running and try again."
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmRevoke) {
        AlertDialog(
            onDismissRequest = { if (!bulkBusy) confirmRevoke = false },
            title = { Text("Revoke all root access?", color = TiraText) },
            text = {
                Text(
                    "Clear the allowlist for all ${allowed.size} allowed apps? " +
                        "New requests from apps will be denied until you allow them again. " +
                        "Trusted ADB shell and Cleanroot keep root.",
                    color = TiraTextDim,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !bulkBusy,
                    onClick = {
                        confirmRevoke = false
                        bulkBusy = true
                        error = null
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { RootPolicy.clearAll() }
                            bulkBusy = false
                            if (ok) {
                                reload++
                            } else {
                                error = "Failed to clear the allowlist. " +
                                    "Check that rootd is running and try again."
                            }
                        }
                    },
                ) { Text("Revoke all", color = TiraRed) }
            },
            dismissButton = {
                TextButton(enabled = !bulkBusy, onClick = { confirmRevoke = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun RootAppRow(
    app: RootApp,
    enabled: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        contentColor = TiraText,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.Android,
                contentDescription = null,
                tint = if (app.allowed) OkGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    app.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TiraText,
                )
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = TiraTextDim,
                )
                Text(
                    "uid ${app.uid}" +
                        if (app.isSystem) " · system" else "" +
                        if (app.sharedUidCount > 1) " · shared UID (${app.sharedUidCount} packages)" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (app.sharedUidCount > 1) TiraCaramel
                    else TiraTextDim,
                )
                if (app.sharedUidCount > 1) {
                    Text(
                        "Shared UID: allowing this app grants root to ${app.sharedUidCount} packages.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TiraCaramel,
                    )
                }
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
            } else {
                Switch(
                    colors = tiraSwitchColors(),
                    checked = app.allowed,
                    enabled = enabled,
                    onCheckedChange = onToggle,
                )
            }
        }
    }
}
