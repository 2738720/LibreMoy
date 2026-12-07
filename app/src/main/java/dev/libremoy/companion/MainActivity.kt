package dev.libremoy.companion

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import dev.libremoy.companion.ui.screens.DashboardScreen
import dev.libremoy.companion.ui.screens.NotificationsScreen
import dev.libremoy.companion.ui.screens.SettingsScreen
import dev.libremoy.companion.ui.screens.VoiceRecordingsScreen
import dev.libremoy.companion.ui.screens.WatchScreen
import dev.libremoy.companion.ui.theme.LibreMoyTheme
import dev.libremoy.companion.viewmodel.MainViewModel

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestBlePermissions()
        setContent {
            LibreMoyTheme {
                LibreMoyRoot()
            }
        }
    }

    private fun requestBlePermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@Composable
private fun LibreMoyRoot(vm: MainViewModel = hiltViewModel()) {
    val tabs = listOf(
        NavTab("Dashboard", Icons.Outlined.Dashboard),
        NavTab("Watch", Icons.Outlined.Watch),
        NavTab("Notifications", Icons.Outlined.Notifications),
        NavTab("Settings", Icons.Outlined.Settings)
    )
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showingRecordings by rememberSaveable { mutableStateOf(false) }

    if (showingRecordings) {
        VoiceRecordingsScreen(
            vm = vm,
            onBack = { showingRecordings = false }
        )
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        val mod = Modifier.padding(innerPadding)
        when (selectedTab) {
            0 -> DashboardScreen(vm, onOpenRecordings = { showingRecordings = true }, modifier = mod)
            1 -> WatchScreen(vm, onOpenRecordings = { showingRecordings = true }, modifier = mod)
            2 -> NotificationsScreen(vm, mod)
            3 -> SettingsScreen(vm, onOpenRecordings = { showingRecordings = true }, modifier = mod)
        }
    }
}
